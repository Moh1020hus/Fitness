package app.offlinefit

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.offlinefit.core.*
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

val kg get() = t("kg", "كغ")
/** A signed number that keeps its sign on the left side in Arabic too. */
fun signed(x: Double, digits: Int = 1, after: String = "") = "\u200e%+.${digits}f".format(Locale.US, x) + after + "\u200e"
fun signed(x: Int) = "\u200e%+,d\u200e".format(Locale.US, x)
private fun weekday(day: Long) = LocalDate.ofEpochDay(day).dayOfWeek.value
/** The Monday of the week of [day]. */
fun monday(day: Long) = day - (weekday(day) - 1)
private fun weighs(n: Int) = when (n) { 1 -> "قياس وزن واحد"; 2 -> "قياسي وزن"; in 3..10 -> "$n قياسات وزن"; else -> "$n قياس وزن" }
private fun days(n: Int) = t(if (n == 1) "1 day" else "$n days", when (n) { 1 -> "يوم واحد"; 2 -> "يومان"; in 3..10 -> "$n أيام"; else -> "$n يومًا" })

/** The goal that runs now. People who had one before version 2.2 get it from their details and first weigh-in. */
val AppData.shownGoal: GoalRecord? get() = goalNow ?: profile?.let { p -> weighIns.firstOrNull().let { GoalRecord(it?.epochDay ?: return@let null, it.kg, p.goal, p.targetWeightKg) } }

// The bottom bar page

@Composable
fun StrategyScreen(vm: FitViewModel) {
    val d = vm.data; val plan = vm.plan ?: return; val g = d.program
    Page(t("Strategy", "الخطة"), end = 96.dp) {
        if (g != null) {
            val left = (g.nextCheck() - vm.today).toInt()
            val whole = (g.nextCheck() - g.lastCheck).toInt().coerceAtLeast(1)
            Box(Modifier.fillMaxWidth(), Alignment.Center) {
                Ring(1f - left.coerceAtLeast(0) / whole.toFloat(), pal.energy, Modifier.size(170.dp).then(if (left <= 0) Modifier.press { vm.open(Screen.CheckIn) } else Modifier), 8.dp, pal.energyTrack) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        if (left > 0) { Text("$left", style = Type.huge.copy(fontSize = 44.sp), color = pal.energy); Soft(t(if (left == 1) "day until your\ncheck-in" else "days until your\ncheck-in", "أيام حتى\nالمراجعة"), align = TextAlign.Center) }
                        else { Icon(Icons.Rounded.EventAvailable, null, Modifier.size(40.dp), tint = pal.energy); Text(t("Check-in\nis ready", "المراجعة\nجاهزة"), style = Type.head, textAlign = TextAlign.Center) }
                    }
                }
            }
            if (left <= 0) MainButton(t("Start the check-in", "ابدأ المراجعة")) { vm.open(Screen.CheckIn) }
            FitCard(t("Your program", "برنامجك"), t("Since ${shortDate(g.start)}", "منذ ${shortDate(g.start)}") + sep + g.diet.label, onOpen = { vm.open(Screen.ProgramReady(false)) }) {
                WeekPlan(vm)
                CardLink(t("Change the program", "تغيير البرنامج")) { vm.open(Screen.Setup(SetupMode.PROGRAM)) }
            }
        } else FitCard(t("Get your own program", "احصل على برنامجك"), t("About one minute", "حوالي دقيقة واحدة")) {
            Soft(t("Choose how you like to eat. You get a plan for every day of the week, and each Monday it adapts to what your body really burns.", "اختر طريقة أكلك المفضلة، لتحصل على خطة لكل يوم في الأسبوع تتكيف كل اثنين مع ما يحرقه جسمك فعليًا."), style = Type.body)
            MainButton(t("Set up my program", "إعداد برنامجي")) { vm.open(Screen.Setup(SetupMode.NEW)) }
        }
        d.shownGoal?.let { goal ->
            Private(vm, t("Goal", "الهدف")) { FitCard(goal.goal.label, goal.targetKg?.let { t("Target ${it.short()} kg", "الهدف ${it.short()} كغ") }, onOpen = { vm.open(Screen.GoalPage) }) {
                GoalBar(vm, goal, WeightTrend.smooth(d.weighIns).lastOrNull()?.kg ?: goal.startKg)
            } }
        }
        plan.notes.forEach { Card { Text(it, style = Type.sub, color = pal.orange) } }
        Group {
            RowItem(t("Goal progress", "التقدم نحو الهدف"), lead = { Badge(Icons.Rounded.Flag, pal.energy) }, chevron = true) { vm.open(Screen.GoalPage) }; Divider(64.dp)
            RowItem(t("Calories you burn", "السعرات التي تحرقها"), value = vm.plans.burn(vm.today).kcal.grouped(), lead = { Badge(Icons.Rounded.LocalFireDepartment, pal.orange) }, chevron = true) { vm.open(Screen.BurnPage) }; Divider(64.dp)
            if (g != null) { RowItem(t("Your first 30 days", "أول 30 يومًا"), lead = { Badge(Icons.Rounded.Timeline, pal.accent) }, chevron = true) { vm.open(Screen.FirstDays) }; Divider(64.dp) }
            if (g != null) { RowItem(t("Edit goal", "تعديل الهدف"), lead = { Badge(Icons.Rounded.Edit, pal.accent) }, chevron = true) { vm.open(Screen.Setup(SetupMode.GOAL)) }; Divider(64.dp) }
            RowItem(t("New goal", "هدف جديد"), lead = { Badge(Icons.Rounded.Add, pal.accent) }, chevron = true) { vm.open(Screen.Setup(SetupMode.NEW)) }
        }
        val old = d.goals.filter { it.end != null }.reversed()
        if (old.isNotEmpty() && !shut(vm, Lock.BODY)) Group(t("Goal history", "سجل الأهداف")) { old.forEachIndexed { i, o ->
            if (i > 0) Divider()
            RowItem(o.goal.label, sub = t("${shortDate(o.start)} to ${shortDate(o.end!!)}", "${shortDate(o.start)} إلى ${shortDate(o.end!!)}"), value = o.endKg?.let { "${signed(it - o.startKg)} $kg" })
        } }
    }
}

/** Start, now and target on one line. */
@Composable
private fun GoalBar(vm: FitViewModel, g: GoalRecord, now: Double) {
    val done = now - g.startKg
    if (g.targetKg == null || g.goal == Goal.MAINTAIN) {
        BigNumber(now.short(), kg)
        Soft(t("${signed(done)} kg since ${shortDate(g.start)}", "${signed(done)} كغ منذ ${shortDate(g.start)}"))
        return
    }
    val target = g.targetKg!!; val way = target - g.startKg
    val part = if (abs(way) < 0.05) 1f else (done / way).toFloat()
    BigNumber(abs(target - now).short(), if ((target - now) * way <= 0) t("kg past your target", "كغ بعد الهدف") else t("kg to go", "كغ متبقية"))
    val shown by animateFloatAsState(part.coerceIn(0f, 1f), label = "goal")
    Box(Modifier.fillMaxWidth().height(12.dp).clip(CircleShape).background(pal.energyTrack)) { if (part > 0) Box(Modifier.fillMaxWidth(shown.coerceAtLeast(0.03f)).fillMaxHeight().clip(CircleShape).background(pal.energy)) }
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Soft("${g.startKg.short()} $kg", style = Type.note); Soft(t("${(part.coerceIn(0f, 1f) * 100).roundToInt()}% done", "اكتمل ${(part.coerceIn(0f, 1f) * 100).roundToInt()}%"), style = Type.note); Soft("${target.short()} $kg", style = Type.note) }
}

/** Seven columns from Monday to Sunday: calories on top, then protein, fat and carbs, each as tall as its share. */
@Composable
fun WeekPlan(vm: FitViewModel) {
    // A normal week: what one moved today does not belong here.
    val d = vm.data; val p = d.currentProfile ?: return; val g = d.program?.let { it.copy(targets = it.targets.takeLast(1)) } ?: return
    val base = vm.plan ?: return
    val first = monday(vm.today)
    val week = (0..6).map { Programs.plan(base, p, g, first + it) }
    WeekColumns(week, weekday(vm.today) - 1)
}

@Composable
fun WeekColumns(week: List<WeightPlan>, today: Int?) {
    val ink = if (pal.dark) Color(0xFF202125) else Color.White
    val top = week.maxOf { it.targetKcal }.toFloat()
    Row(Modifier.fillMaxWidth().semantics { contentDescription = week.mapIndexed { i, w -> t("${dayShort(i + 1)}: ${w.targetKcal} kcal, protein ${w.proteinG}, fat ${w.fatG}, carbs ${w.carbsG} g", "${dayShort(i + 1)}: ${w.targetKcal} سعرة، بروتين ${w.proteinG}، دهون ${w.fatG}، كربوهيدرات ${w.carbsG} غ") }.joinToString(". ") }, Arrangement.spacedBy(5.dp), Alignment.Bottom) {
        week.forEachIndexed { i, w ->
            Column(Modifier.weight(1f).clearAndSetSemantics { }, Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
                Text("${w.targetKcal}", style = Type.tiny.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, softWrap = false)
                listOf(Triple(w.proteinG, 4, pal.protein), Triple(w.fatG, 9, pal.fat), Triple(w.carbsG, 4, pal.carbs)).forEach { (g, k, c) ->
                    Box(Modifier.fillMaxWidth().height((190 * g * k / top).dp.coerceAtLeast(20.dp)).clip(RoundedCornerShape(6.dp)).background(c), Alignment.Center) { Text("$g", style = Type.note, color = ink, maxLines = 1) }
                }
                Text(letter(i + 1), style = Type.note.copy(fontWeight = FontWeight.Bold), color = if (i == today) pal.accent else pal.soft)
            }
        }
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally)) { listOf(t("Protein, g", "بروتين، غ") to pal.protein, t("Fat, g", "دهون، غ") to pal.fat, t("Carbs, g", "كارب، غ") to pal.carbs).forEach { (l, c) -> Key(l, c) } }
}

@Composable
fun Key(text: String, color: Color) = Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(8.dp).clip(CircleShape).background(color)); Spacer(Modifier.width(6.dp)); Soft(text, style = Type.note, maxLines = 1) }

// Setting up

private enum class Step { GOAL, DIET, FLOOR, TRAINING, DAYS, PROTEIN }

@Composable
fun SetupScreen(vm: FitViewModel, mode: SetupMode) {
    val d = vm.data; val p = d.currentProfile ?: return; val old = d.program
    val steps = when (mode) { SetupMode.NEW -> Step.entries; SetupMode.GOAL -> listOf(Step.GOAL); SetupMode.PROGRAM -> Step.entries - Step.GOAL }
    var at by rememberSaveable { mutableIntStateOf(0) }
    var goal by rememberSaveable { mutableStateOf(p.goal) }
    var rate by rememberSaveable { mutableDoubleStateOf(p.weeklyRateKg) }
    var target by rememberSaveable { mutableStateOf(p.targetWeightKg?.short().orEmpty()) }
    var diet by rememberSaveable { mutableStateOf(old?.diet ?: Diet.BALANCED) }
    var low by rememberSaveable { mutableStateOf(old?.lowFloor ?: false) }
    var training by rememberSaveable { mutableStateOf(old?.training ?: if (d.trainingPlan != null) TrainingKind.LIFTING else TrainingKind.NONE) }
    var high by rememberSaveable { mutableStateOf(old?.highDays?.toList() ?: emptyList()) }
    var shift by rememberSaveable { mutableStateOf(high.isNotEmpty()) }
    var protein by rememberSaveable { mutableStateOf(old?.protein ?: ProteinLevel.MODERATE) }
    val goalKg = target.num()
    val burn = vm.plans.burn(vm.today).kcal

    fun finish() {
        val wish = goalKg?.takeIf { goal != Goal.MAINTAIN }
        val new = p.copy(goal = goal, weeklyRateKg = rate, targetWeightKg = wish, kcalAdjustment = p.kcalAdjustment)
        vm.update { x ->
            val safe = Planner.plan(new, vm.year).goal
            val g = FoodProgram(vm.today, diet, low, training, if (shift) high.toSet() else emptySet(), protein)
            // Changing something keeps the start day and what was planned before.
            val kept = if (old != null && mode != SetupMode.NEW) g.copy(start = old.start, targets = old.targets) else g
            val after = Programs.retarget(kept, new, safe, burn, vm.today, new.weightKg)
            val now = GoalRecord(vm.today, new.weightKg, goal, wish)
            val running = x.goalNow
            x.copy(profile = new, program = after).let { y ->
                if (mode == SetupMode.NEW || running == null || running.goal != goal) y.withGoal(now) else y.copy(goals = y.goals.map { if (it == running) it.copy(targetKg = wish) else it })
            }
        }
        vm.replace(Screen.ProgramReady(mode == SetupMode.NEW))
    }
    fun back() { if (at > 0) at-- else vm.back() }
    BackHandler(at > 0) { at-- }
    val step = steps[at]
    val wrongWay = goalKg != null && ((goal == Goal.LOSE && goalKg >= p.weightKg) || (goal == Goal.GAIN && goalKg <= p.weightKg))
    val ok = when (step) { Step.GOAL -> goal == Goal.MAINTAIN || target.isEmpty() || (goalKg != null && goalKg in 30.0..300.0 && !wrongWay); Step.DAYS -> !shift || high.size in 1..4; else -> true }
    Page(if (mode == SetupMode.GOAL) t("Edit goal", "تعديل الهدف") else t("Program setup", "إعداد البرنامج"), ::back, bottom = {
        MainButton(if (at == steps.lastIndex) t("Finish", "إنهاء") else t("Next", "التالي"), enabled = ok) { if (at < steps.lastIndex) at++ else finish() }
    }) {
        if (steps.size > 1) Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp).semantics { contentDescription = t("Step ${at + 1} of ${steps.size}", "الخطوة ${at + 1} من ${steps.size}") }, Arrangement.spacedBy(5.dp)) {
            steps.indices.forEach { Box(Modifier.weight(1f).height(5.dp).clip(CircleShape).background(if (it <= at) pal.accent else pal.fill)) }
        }
        when (step) {
            Step.GOAL -> {
                Asked(t("What is your goal?", "ما هو هدفك؟"), null)
                Segments(Goal.entries, goal, { when (it) { Goal.LOSE -> t("Lose", "إنقاص"); Goal.MAINTAIN -> t("Maintain", "ثبات"); Goal.GAIN -> t("Gain", "زيادة") } }) { goal = it }
                if (goal != Goal.MAINTAIN) {
                    val paces = if (goal == Goal.LOSE) listOf(0.25, 0.5, 0.75, 1.0) else listOf(0.15, 0.25, 0.5)
                    LaunchedEffect(goal) { if (rate !in paces) rate = if (goal == Goal.LOSE) 0.5 else 0.25 }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(t("Pace, kg a week", "السرعة، كغ في الأسبوع"), style = Type.head); Segments(paces, rate, { "$it" }) { rate = it }
                    }
                    Group(note = if (wrongWay) t("This target does not fit the goal. You weigh ${p.weightKg.short()} kg now.", "هذا الوزن لا يناسب الهدف. وزنك الآن ${p.weightKg.short()} كغ.") else null) { NumberRow(t("Target weight", "الوزن المستهدف"), target, kg, error = wrongWay) { target = it } }
                    val try0 = Planner.plan(p.copy(goal = goal, weeklyRateKg = rate, targetWeightKg = goalKg), vm.year)
                    val average = Programs.weekly(p.copy(weeklyRateKg = rate), try0.goal, burn, low)
                    val change = (average - burn) * 7 / Planner.KCAL_PER_KG
                    Card {
                        BigNumber(average.grouped(), t("kcal a day on average", "سعرة يوميًا في المتوسط"))
                        Soft(t("You burn about ${burn.grouped()} kcal. This changes your weight by ${signed(change, 2)} kg a week, ${signed(change / p.weightKg * 100, after = "%")} of it.", "تحرق حوالي ${burn.grouped()} سعرة. هذا يغيّر وزنك بمقدار ${signed(change, 2)} كغ في الأسبوع، أي ${signed(change / p.weightKg * 100, after = "%")} منه."))
                        if (goalKg != null && !wrongWay && abs(change) > 0.05) Soft(t("Around ${longDate(vm.today + ((goalKg - p.weightKg) / change * 7).roundToInt().coerceIn(0, 3650))} at this pace.", "حوالي ${longDate(vm.today + ((goalKg - p.weightKg) / change * 7).roundToInt().coerceIn(0, 3650))} بهذه السرعة."))
                        try0.notes.filter { try0.goal != goal || goalKg != null }.forEach { Text(it, style = Type.sub, color = pal.orange) }
                    }
                }
            }
            Step.DIET -> { Asked(t("How do you like to eat?", "كيف تفضّل أن تأكل؟"), t("All of these work when the calories fit. Take the one you enjoy most.", "كلها تنجح إذا كانت السعرات مناسبة، فاختر ما تستمتع به.")); Options(Diet.entries, diet, { it.label }, { it.detail }) { diet = it } }
            Step.FLOOR -> {
                Asked(t("How low may your calories go?", "إلى أي حد يمكن أن تنخفض سعراتك؟"), t("The program never plans less than this, whatever pace you chose.", "لا يخطط البرنامج لأقل من هذا أبدًا مهما كانت السرعة المختارة."))
                Options(listOf(false, true), low, { if (it) t("Lower limit", "حد أدنى منخفض") else t("Usual limit", "الحد المعتاد") }, { t("At least ${Programs.floor(p.sex, it).grouped()} kcal a day", "${Programs.floor(p.sex, it).grouped()} سعرة يوميًا على الأقل") + if (it) "" else t(", recommended", "، موصى به") }) { low = it }
                if (low) Card { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Icon(Icons.Rounded.Warning, null, Modifier.size(22.dp), tint = pal.orange); Text(t("So little food makes it hard to get enough vitamins and to train well. Please talk to a doctor before you stay this low for weeks.", "كمية طعام بهذا القدر تجعل الحصول على الفيتامينات والتدريب الجيد صعبًا. استشر طبيبًا قبل الاستمرار عليها لأسابيع."), Modifier.weight(1f), style = Type.sub) } }
            }
            Step.TRAINING -> { Asked(t("Will you train during the program?", "هل ستتدرب خلال البرنامج؟"), t("This decides how much protein your muscles need.", "هذا يحدد كمية البروتين التي تحتاجها عضلاتك.")); Options(TrainingKind.entries, training, { it.label }, { null }) { training = it } }
            Step.DAYS -> {
                Asked(t("How should calories be spread?", "كيف توزَّع السعرات؟"), t("The week as a whole stays the same.", "مجموع الأسبوع يبقى نفسه."))
                Options(listOf(false, true), shift, { if (it) t("More on some days", "أكثر في بعض الأيام") else t("The same every day", "متساوية كل يوم") }, { if (it) t("For training days or weekends, a little less on the others", "لأيام التدريب أو نهاية الأسبوع، وأقل قليلًا في غيرها") else t("Simple and steady", "بسيط وثابت") }) { shift = it; if (it && high.isEmpty()) high = listOf(6, 7) }
                if (shift) Group(t("Days with more", "أيام أكثر"), t("Choose 1 to 4 days.", "اختر من يوم إلى 4 أيام.")) {
                    Row(Modifier.fillMaxWidth().padding(8.dp), Arrangement.SpaceBetween) { (1..7).forEach { x ->
                        val on = x in high
                        Box(Modifier.weight(1f).height(48.dp).press { high = if (on) high - x else high + x }.semantics { selected0(on); contentDescription = dayName(3L + x, -9) }, Alignment.Center) {
                            Box(Modifier.size(38.dp).clip(CircleShape).background(if (on) pal.accent else pal.fill), Alignment.Center) { Text(letter(x), style = Type.head, color = if (on) pal.onAccent else pal.text) }
                        }
                    } }
                }
            }
            Step.PROTEIN -> {
                Asked(t("How much protein?", "كم من البروتين؟"), t("More protein keeps you full and protects muscles. Medium is enough for most people.", "البروتين الأكثر يشبعك ويحمي العضلات. المتوسط يكفي معظم الناس."))
                Options(ProteinLevel.entries, protein, { it.label }, { t("${it.perKg(training)} g for each kg of body weight", "${it.perKg(training)} غ لكل كغ من وزن الجسم") }) { protein = it }
            }
        }
    }
}
private fun androidx.compose.ui.semantics.SemanticsPropertyReceiver.selected0(on: Boolean) { this[androidx.compose.ui.semantics.SemanticsProperties.Selected] = on }

@Composable
private fun Asked(title: String, sub: String?) = Column(Modifier.padding(horizontal = 4.dp, vertical = 6.dp), Arrangement.spacedBy(6.dp)) { Text(title, style = Type.large.copy(fontSize = 28.sp, lineHeight = 36.sp)); sub?.let { Soft(it, style = Type.body) } }

/** Large cards of which one is chosen. */
@Composable
private fun <T> Options(all: List<T>, chosen: T, label: (T) -> String, sub: (T) -> String?, onPick: (T) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    all.forEach { o ->
        val on = o == chosen
        Row(Modifier.fillMaxWidth().press(role = androidx.compose.ui.semantics.Role.RadioButton) { onPick(o) }.semantics { selected0(on) }.clip(RoundedCornerShape(12.dp)).background(if (on) pal.accent.copy(alpha = 0.2f) else pal.card).heightIn(min = 68.dp).padding(16.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Icon(if (on) Icons.Rounded.RadioButtonChecked else Icons.Rounded.RadioButtonUnchecked, null, Modifier.size(24.dp), tint = if (on) pal.accent else pal.soft)
            Column(Modifier.weight(1f)) { Text(label(o), style = Type.head); sub(o)?.let { Soft(it) } }
        }
    }
}

// The finished program

@Composable
fun ReadyScreen(vm: FitViewModel, new: Boolean) {
    val d = vm.data; val g = d.program ?: return; val p = d.currentProfile ?: return; val plan = vm.plan ?: return
    val now = g.on(vm.today); val goal = vm.plans.goal
    fun done() { vm.tab(Screen.Strategy) }
    if (new) BackHandler { done() }
    Page(if (new) t("Your program is ready", "برنامجك جاهز") else t("Your program", "برنامجك"), { if (new) done() else vm.back() }, bottom = if (new) ({ MainButton(t("What happens next", "ماذا بعد")) { vm.replace(Screen.FirstDays) } }) else null) {
        Card { WeekPlan(vm) }
        Text(t("How it was made", "كيف تم إعداده"), Modifier.padding(horizontal = 8.dp).padding(top = 6.dp), style = Type.title)
        val e = vm.plans.burn(vm.today)
        val perWeek = (now.kcal - now.burn) * 7 / Planner.KCAL_PER_KG
        Card {
            Numbered(1, t("You burn about ${now.burn.grouped()} kcal a day", "تحرق حوالي ${now.burn.grouped()} سعرة يوميًا"), if (e.trust < 0.05) t("From your age, height, weight and activity. After some days of logging, your own data takes over.", "من عمرك وطولك ووزنك ونشاطك. بعد أيام من التسجيل تحل بياناتك محلها.") else t("From what you ate and how your weight moved, together with the formula.", "مما أكلته وكيف تغيّر وزنك، مع المعادلة."))
            Numbered(2, if (goal == Goal.MAINTAIN) t("You eat what you burn", "تأكل بقدر ما تحرق") else t("You eat ${now.kcal.grouped()} kcal on average", "تأكل ${now.kcal.grouped()} سعرة في المتوسط"),
                if (goal == Goal.MAINTAIN) t("This keeps your weight where it is.", "هذا يحافظ على وزنك.") else t("${signed(now.kcal - now.burn)} kcal a day, or ${signed(perWeek, 2)} kg a week. That is ${signed(perWeek / now.kg * 100, after = "%")} of your weight.", "${signed(now.kcal - now.burn)} سعرة يوميًا، أي ${signed(perWeek, 2)} كغ في الأسبوع، وهو ${signed(perWeek / now.kg * 100, after = "%")} من وزنك."))
            Numbered(3, t("${plan.proteinG} g of protein", "${plan.proteinG} غ من البروتين"), t("${g.protein.perKg(g.training)} g for each kg, for ${g.training.label.lowercase()}.", "${g.protein.perKg(g.training)} غ لكل كغ، مع: ${g.training.label}.") + if (plan.bmi > 30) t(" Counted on a lower weight, because body fat needs no protein.", " محسوبة على وزن أقل لأن دهون الجسم لا تحتاج بروتينًا.") else "")
            Numbered(4, t("Fat and carbs share the rest", "الدهون والكربوهيدرات تتقاسمان الباقي"), "${g.diet.label}: ${g.diet.detail}.")
            if (g.highDays.isNotEmpty()) Numbered(5, t("More on ${days(g.highDays.size)}", "أيام بسعرات أكثر"), g.highDays.sorted().joinToString(sep) { dayName(3L + it, -9) })
        }
        plan.notes.forEach { Card { Text(it, style = Type.sub, color = pal.orange) } }
        if (d.followActivity) Soft(t("On days with more or fewer steps than usual, the target of that day moves with you.", "في الأيام التي تمشي فيها أكثر أو أقل من المعتاد يتغير هدف ذلك اليوم معك."), Modifier.padding(horizontal = 8.dp), Type.note)
        Soft(t("These are estimates for healthy adults and not medical advice.", "هذه تقديرات للبالغين الأصحاء وليست نصيحة طبية."), Modifier.padding(horizontal = 8.dp), Type.note)
    }
}

@Composable
private fun Numbered(n: Int, title: String, text: String) = Row(Modifier.padding(vertical = 4.dp), Arrangement.spacedBy(14.dp)) {
    Box(Modifier.size(30.dp).clip(CircleShape).background(pal.accent.copy(alpha = 0.2f)), Alignment.Center) { Text("$n", style = Type.head.copy(fontSize = 15.sp), color = pal.accent) }
    Column(Modifier.weight(1f)) { Text(title, style = Type.head); Soft(text) }
}

@Composable
fun FirstDaysScreen(vm: FitViewModel) {
    val g = vm.data.program ?: return
    val first = FoodProgram(g.start).nextCheck()
    data class Point(val day: Long, val icon: ImageVector, val title: String, val text: String)
    val points = listOf(
        Point(g.start, Icons.Rounded.EditNote, t("Log your food and weight", "سجّل طعامك ووزنك"), t("Every day if you can. Missed days are fine, they are simply left out.", "كل يوم إن استطعت. الأيام الناقصة لا تضر، فهي تُستبعد ببساطة.")),
        Point(g.start + 3, Icons.Rounded.LocalFireDepartment, t("Your own burn starts to show", "يبدأ حرقك الفعلي بالظهور"), t("With 3 days of food and 3 weigh-ins, the estimate begins to follow your body.", "مع 3 أيام من الطعام و3 قياسات وزن يبدأ التقدير باتباع جسمك.")),
        Point(first, Icons.Rounded.EventAvailable, t("First check-in", "المراجعة الأولى"), t("Every Monday you see how the week went. You decide whether the new targets count.", "كل اثنين ترى نتائج الأسبوع وتقرر أنت اعتماد الأهداف الجديدة.")),
        Point(g.start + 30, Icons.Rounded.AutoAwesome, t("Made for you", "مصمم لك"), t("After a month the numbers come mostly from your own data.", "بعد شهر تأتي الأرقام في معظمها من بياناتك أنت.")),
    )
    Page(t("Your first 30 days", "أول 30 يومًا"), { vm.back() }, bottom = { MainButton(t("Done", "تم")) { vm.tab(Screen.Strategy) } }) {
        Column(Modifier.padding(horizontal = 4.dp)) { points.forEachIndexed { i, x ->
            val past = x.day <= vm.today
            Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(16.dp)) {
                Column(Modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Badge(x.icon, if (past) pal.energy else pal.accent, 44.dp)
                    if (i < points.lastIndex) Box(Modifier.width(2.dp).weight(1f).background(if (points[i + 1].day <= vm.today) pal.energy else pal.line))
                }
                Column(Modifier.weight(1f).padding(bottom = 28.dp)) { Soft(if (i == 0) t("From ${shortDate(x.day)}", "من ${shortDate(x.day)}") else longDate(x.day), style = Type.note); Text(x.title, style = Type.head); Soft(x.text) }
            }
        } }
    }
}

// Weekly check-in

@Composable
fun CheckInScreen(vm: FitViewModel) {
    val d = vm.data; val g = d.program ?: return; val p = d.currentProfile ?: return; val base = vm.plan ?: return
    // Kept as it was when the page opened: accepting it must not change what is shown while the page leaves.
    val e = remember { vm.plans.burn(vm.today) }; val new = remember { vm.proposed()!!.targets.last() }; val old = remember { g.targets.last() }
    val from = g.lastCheck; val days = (from until vm.today).toList()
    val eaten = days.map { d.totals(it).kcal }.filter { it > 0 }
    val line = WeightTrend.smooth(d.weighIns); val then = line.lastOrNull { it.epochDay <= from } ?: line.firstOrNull { it.epochDay > from }; val now = line.lastOrNull()
    val enough = e.trust > 0
    fun close(accept: Boolean) { vm.checkIn(accept); vm.message = if (accept && new.kcal != old.kcal) t("Your new targets are set", "تم ضبط أهدافك الجديدة") else t("Your targets stay the same", "أهدافك تبقى كما هي"); vm.back() }
    Page(t("Weekly check-in", "المراجعة الأسبوعية"), { vm.back() }, above = t("${shortDate(from)} to ${shortDate(vm.today - 1)}", "${shortDate(from)} إلى ${shortDate(vm.today - 1)}"), bottom = {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MainButton(if (new.kcal == old.kcal) t("Done", "تم") else t("Keep the old", "إبقاء القديم"), Modifier.weight(1f), quiet = true) { close(new.kcal == old.kcal) }
            if (new.kcal != old.kcal) MainButton(t("Use the new", "اعتماد الجديد"), Modifier.weight(1f)) { close(true) }
        }
    }) {
        Group(t("Your week", "أسبوعك")) {
            RowItem(t("Days with food logged", "أيام سُجّل طعامها"), value = "${eaten.size} / ${days.size}"); Divider()
            RowItem(t("Eaten on average", "متوسط ما أكلته"), value = if (eaten.isEmpty()) "–" else "${eaten.average().roundToInt().grouped()} $kcalUnit"); Divider()
            RowItem(t("Weight trend", "اتجاه الوزن"), value = if (then == null || now == null || then == now) "–" else "${signed(now.kg - then.kg, 2)} $kg")
        }
        Card {
            Text(t("Calories you burn", "السعرات التي تحرقها"), style = Type.head)
            FromTo(old.burn, e.kcal)
            Soft(if (enough) t("Worked out from ${e.foodDays} days of food and ${e.weighIns} weigh-ins.", "محسوبة من ${e.foodDays} يوم طعام و${weighs(e.weighIns)}.") else t("There is not enough data yet, so this is still the formula. It needs 3 days of food and 3 weigh-ins within 4 weeks.", "لا توجد بيانات كافية بعد، لذلك ما زالت هذه نتيجة المعادلة. يلزم 3 أيام من الطعام و3 قياسات وزن خلال 4 أسابيع."))
        }
        Card {
            Text(t("Your daily target", "هدفك اليومي"), style = Type.head)
            FromTo(old.kcal, new.kcal)
            Soft(when { new.kcal == old.kcal -> t("Nothing needs to change.", "لا حاجة لأي تغيير."); abs(new.kcal - old.kcal) == WEEKLY_LIMIT -> t("One check-in changes at most $WEEKLY_LIMIT kcal, so that one unusual week does not count too much.", "تغيّر المراجعة الواحدة $WEEKLY_LIMIT سعرة كحد أقصى، حتى لا يؤثر أسبوع غير معتاد كثيرًا."); else -> t("This keeps you on the pace you chose.", "هذا يبقيك على السرعة التي اخترتها.") })
        }
        if (new.kcal != old.kcal) { val first = monday(vm.today); Card { Text(t("The new week", "الأسبوع الجديد"), style = Type.head); WeekColumns((0..6).map { Programs.plan(base, p, g.copy(start = first, targets = listOf(new)), first + it) }, null) } }
        base.notes.forEach { Card { Text(it, style = Type.sub, color = pal.orange) } }
    }
}

@Composable
private fun FromTo(old: Int, new: Int) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    if (old != new) { Text(old.grouped(), style = Type.number, color = pal.soft); Icon(Icons.AutoMirrored.Rounded.ArrowForward, t("now", "الآن"), Modifier.size(20.dp), tint = pal.soft) }
    BigNumber(new.grouped(), kcalUnit)
    if (old != new) Soft(signed(new - old), style = Type.head)
}

// Goal and burn pages

@Composable
fun GoalScreen(vm: FitViewModel) {
    val d = vm.data; val g = d.shownGoal; val plan = vm.plan ?: return
    var trend by rememberSaveable { mutableStateOf(true) }
    Page(t("Goal progress", "التقدم نحو الهدف"), { vm.back() }) {
        if (g == null) { Empty(Icons.Rounded.Flag, t("No weigh-ins yet", "لا توجد قياسات بعد"), t("Save your weight once to start.", "سجّل وزنك مرة للبدء.")); MainButton(t("Weigh in", "سجّل الوزن")) { vm.open(Screen.Weight) }; return@Page }
        Segments(listOf(false, true), trend, { if (it) t("Weight trend", "اتجاه الوزن") else t("Scale weight", "وزن الميزان") }) { trend = it }
        val points = (if (trend) WeightTrend.smooth(d.weighIns) else d.weighIns).filter { it.epochDay >= g.start }
        val now = points.lastOrNull()?.kg ?: g.startKg
        FitCard(g.goal.label, t("Since ${shortDate(g.start)}, ${days((vm.today - g.start).toInt())}", "منذ ${shortDate(g.start)}، ${days((vm.today - g.start).toInt())}")) { GoalBar(vm, g, now) }
        // Start against now
        val toward = if (g.goal == Goal.MAINTAIN) abs(now - g.startKg) <= 1 else (now - g.startKg) * (if (g.goal == Goal.LOSE) -1 else 1) >= 0
        FitCard(t("Start and now", "البداية والآن")) {
            val top = maxOf(g.startKg, now, g.targetKg ?: 0.0); val low = minOf(g.startKg, now, g.targetKg ?: now) - 4
            fun part(v: Double) = ((v - low) / (top - low)).toFloat().coerceIn(0.04f, 1f)
            listOf(Triple(t("Day 1", "اليوم 1"), g.startKg, pal.soft), Triple(t("Now", "الآن"), now, if (toward) pal.energy else pal.red)).forEach { (l, v, c) ->
                Row(verticalAlignment = Alignment.CenterVertically) { Soft(l, Modifier.width(58.dp)); Box(Modifier.weight(1f)) { Box(Modifier.fillMaxWidth(part(v)).height(22.dp).clip(RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp)).background(c)) }; Text("${v.short()} $kg", Modifier.width(76.dp), style = Type.sub.copy(fontWeight = FontWeight.SemiBold), textAlign = TextAlign.End) }
            }
            Key(if (toward) t("Moving toward your goal", "تقترب من هدفك") else t("Moving away from your goal", "تبتعد عن هدفك"), if (toward) pal.energy else pal.red)
            Soft(t("The bars start at ${low.short()} kg, not at zero.", "تبدأ الأعمدة من ${low.short()} كغ وليس من الصفر."), style = Type.note)
        }
        if (points.size > 1) FitCard(t("Since the start", "منذ البداية")) { Lines(points, if (trend) d.weighIns.filter { it.epochDay >= g.start } else null, kg) }
        Group {
            WeightTrend.kgPerWeek(d.weighIns, vm.today)?.let { RowItem(t("Last 4 weeks", "آخر 4 أسابيع"), value = t("${signed(it, 2)} kg a week", "${signed(it, 2)} كغ/أسبوع")); Divider() }
            RowItem(t("Planned", "المخطط"), value = t("${signed(plan.weeklyChangeKg, 2)} kg a week", "${signed(plan.weeklyChangeKg, 2)} كغ/أسبوع"))
            plan.weeksToTarget?.let { Divider(); RowItem(t("Target reached around", "بلوغ الهدف حوالي"), value = longDate(vm.today + it * 7L)) }
        }
        plan.notes.forEach { Card { Text(it, style = Type.sub, color = pal.orange) } }
    }
}

@Composable
fun BurnScreen(vm: FitViewModel) {
    val d = vm.data; val e = remember(d) { vm.plans.burn(vm.today) }
    val line = remember(d) { (29 downTo 0).map { WeighIn(vm.today - it, vm.plans.burn(vm.today - it).kcal.toDouble()) } }
    Page(t("Calories you burn", "السعرات التي تحرقها"), { vm.back() }) {
        FitCard(t("Your burn", "ما تحرقه"), t("Last 30 days", "آخر 30 يومًا")) {
            BigNumber(e.kcal.grouped(), t("kcal a day", "سعرة في اليوم"))
            Lines(line, null, kcalUnit)
        }
        Card {
            Text(t("How sure is this?", "ما مدى دقة هذا؟"), style = Type.head)
            Box(Modifier.fillMaxWidth().height(12.dp).clip(CircleShape).background(pal.energyTrack)) { if (e.trust > 0) Box(Modifier.fillMaxWidth(e.trust.toFloat()).fillMaxHeight().clip(CircleShape).background(pal.energy)) }
            Soft(t("${(e.trust * 100).roundToInt()}% from your own data, the rest from the formula", "${(e.trust * 100).roundToInt()}% من بياناتك والباقي من المعادلة"))
            Divider(0.dp)
            Soft(t("What you eat minus what goes into or out of your weight is what you burn. The app looks at the last 4 weeks: ${e.foodDays} full days of food and ${e.weighIns} weigh-ins. Days with very little logged are left out.", "ما تأكله ناقص ما يدخل في وزنك أو يخرج منه هو ما تحرقه. ينظر التطبيق إلى آخر 4 أسابيع: ${e.foodDays} يوم طعام كامل و${weighs(e.weighIns)}. الأيام شبه الفارغة لا تُحتسب."))
        }
        Group { RowItem(t("By the formula alone", "حسب المعادلة فقط"), value = "${vm.plans.formula.grouped()} $kcalUnit"); Divider(); RowItem(t("At complete rest", "في راحة تامة"), value = "${vm.plan?.bmr?.grouped()} $kcalUnit") }
    }
}
