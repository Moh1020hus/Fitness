package app.offlinefit

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.offlinefit.core.*
import kotlinx.coroutines.delay

fun PlannedExercise.describe(): String {
    val e = ExerciseLibrary[exerciseId] ?: return ""
    val range = if (low == high) "$low" else t("$low to $high", "من $low إلى $high")
    return when (e.measure) {
        Measure.MINUTES -> t("$range minutes", "$range دقيقة")
        Measure.SECONDS -> t("$sets sets of $range seconds", "$sets مجموعات، $range ثانية")
        Measure.REPS -> t("$sets sets of $range reps", "$sets مجموعات، $range تكرار")
    }
}
private fun names(list: List<PlannedExercise>, n: Int = 3) = list.take(n).mapNotNull { ExerciseLibrary[it.exerciseId]?.name }.joinToString(if (Lang.arabic) "، " else ", ") + if (list.size > n) t(" and ${list.size - n} more", " و${list.size - n} غيرها") else ""
private fun minutesText(m: Int) = t("$m min", "$m دقيقة")

private fun groupColor(g: IdeaGroup, p: Palette) = when (g) { IdeaGroup.CALISTHENICS -> p.carbs; IdeaGroup.LEGS -> p.energy; IdeaGroup.PUSH_PULL -> p.protein; IdeaGroup.CORE -> p.fat; IdeaGroup.CARDIO -> p.red; IdeaGroup.MOBILITY -> if (p.dark) Color(0xFFD7AEFB) else Color(0xFF8430CE) }
private fun groupIcon(g: IdeaGroup): ImageVector = when (g) { IdeaGroup.CALISTHENICS -> Icons.Rounded.SportsGymnastics; IdeaGroup.LEGS -> Icons.AutoMirrored.Rounded.DirectionsRun; IdeaGroup.PUSH_PULL -> Icons.Rounded.FitnessCenter; IdeaGroup.CORE -> Icons.Rounded.Bolt; IdeaGroup.CARDIO -> Icons.Rounded.LocalFireDepartment; IdeaGroup.MOBILITY -> Icons.Rounded.SelfImprovement }

@Composable
fun TrainScreen(vm: FitViewModel) {
    val d = vm.data
    val plan = d.trainingPlan
    var idea by remember { mutableStateOf<Pair<WorkoutIdea, String?>?>(null) }
    var program by remember { mutableStateOf<Program?>(null) }
    var day by remember { mutableStateOf<PlannedDay?>(null) }
    val equipment = plan?.equipment ?: Equipment.NONE
    val today = remember(d.workouts, equipment, vm.today) { WorkoutIdeas.suggest(d.workouts, equipment, plan?.level ?: Level.BEGINNER, vm.today) }
    Page(t("Training", "التدريب"), end = 96.dp) {
        d.draft?.let { w ->
            Card {
                Text(t("${w.label} is not finished", "لم تكتمل: ${w.label}"), style = Type.head)
                MainButton(t("Continue", "متابعة"), icon = Icons.Rounded.PlayArrow) { vm.open(Screen.WorkoutNow) }
            }
        }
        if (plan != null && plan.days.isNotEmpty()) {
            val next = plan.days[d.nextTrainingDay()]
            if (d.draft == null) Card {
                Column { Soft(t("Next in your plan", "التالي في خطتك"), style = Type.note.copy(fontWeight = FontWeight.SemiBold)); Text(next.label, style = Type.title); Soft(names(next.exercises)); vm.data.fastDay(vm.today)?.let { f -> val at = f.train(vm.data.fasting!!.trainAfter); Text(t("Ramadan: best at about ${clockText(at)}", "رمضان: الأفضل حوالي ${clockText(at)}"), style = Type.sub, color = pal.accent) } }
                MainButton(t("Start workout", "ابدأ التمرين"), icon = Icons.Rounded.PlayArrow, enabled = next.exercises.isNotEmpty()) { vm.startWorkout(next) }
            }
            EasyWeek(vm)
            CoachCard(vm)
            Group(plan.label, trailing = { LinkButton(t("Edit", "تعديل")) { vm.open(Screen.EditPlan(plan)) } }) {
                plan.days.forEachIndexed { i, x ->
                    if (i > 0) Divider()
                    RowItem(x.label, sub = names(x.exercises), chevron = true, value = d.workouts.lastOrNull { it.dayName == x.name }?.let { dayName(it.epochDay, vm.today).let { n -> if (it.epochDay > vm.today - 7) n else shortDate(it.epochDay) } }) { day = x }
                }
            }
        }
        Column {
            Section(t("Suggested for today", "مقترح لليوم"), Modifier.padding(bottom = 10.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()).height(IntrinsicSize.Max), Arrangement.spacedBy(12.dp)) {
                today.forEach { (x, why) -> IdeaCard(x, why, Modifier.width(230.dp).fillMaxHeight()) { idea = x to why } }
            }
        }
        Group(t("Create", "إنشاء")) {
            RowItem(t("Make your own plan", "أنشئ خطتك الخاصة"), sub = t("Choose the days, exercises, sets and reps", "اختر الأيام والتمارين والمجموعات والتكرارات"), lead = { Badge(Icons.Rounded.Edit, pal.fat) }, chevron = true) {
                vm.open(Screen.EditPlan(TrainingPlan(TrainingGoal.CUSTOM, plan?.level ?: Level.BEGINNER, equipment, 45, emptyList(), System.currentTimeMillis())))
            }
            Divider(60.dp)
            RowItem(t("Build a plan for my goal", "خطة تلقائية حسب هدفي"), sub = t("The app picks everything for you", "التطبيق يختار كل شيء لك"), lead = { Badge(Icons.Rounded.AutoAwesome, pal.protein) }, chevron = true) { vm.open(Screen.BuildPlan) }
            Divider(60.dp)
            RowItem(t("All workouts", "كل التمارين الجاهزة"), sub = t("Calisthenics, leg day, core, cardio", "كاليسثنكس، يوم الأرجل، بطن، كارديو"), lead = { Badge(Icons.Rounded.GridView, pal.carbs) }, chevron = true) { vm.open(Screen.Ideas) }
        }
        Group(t("Ready plans", "خطط جاهزة")) {
            WorkoutIdeas.programs.forEachIndexed { i, p -> if (i > 0) Divider(); RowItem(p.name, sub = p.detail, chevron = true) { program = p } }
        }
        if (d.otherPlans.isNotEmpty()) Group(t("Saved plans", "الخطط المحفوظة"), t("Tap a plan to use it again.", "اضغط على خطة لاستخدامها مجددًا.")) {
            d.otherPlans.forEachIndexed { i, p ->
                if (i > 0) Divider()
                RowItem(p.label, sub = t("${p.days.size} days a week", "${p.days.size} أيام في الأسبوع"), trail = { RoundButton(Icons.Rounded.DeleteOutline, t("Delete ${p.label}", "حذف ${p.label}"), tint = pal.red) { vm.update { it.copy(otherPlans = it.otherPlans - p) } } }) { vm.update { it.withActivePlan(p) } }
            }
        }
    }
    idea?.let { (x, why) -> IdeaSheet(vm, x, why) { idea = null } }
    day?.let { x -> Sheet({ day = null }) { Text(x.label, style = Type.title); ExerciseRows(x.exercises); MainButton(t("Start workout", "ابدأ التمرين"), icon = Icons.Rounded.PlayArrow, enabled = d.draft == null) { day = null; vm.startWorkout(x) } } }
    program?.let { p ->
        Sheet({ program = null }) {
            Column { Text(p.name, style = Type.title); Soft("${p.detail}${if (Lang.arabic) "، " else ", "}${p.equipment.label}") }
            p.sessions.forEach { id -> Group(WorkoutIdeas[id].name) { Rows(WorkoutIdeas[id].exercises) } }
            MainButton(t("Use this plan", "استخدم هذه الخطة")) { vm.update { it.withActivePlan(p.toPlan(System.currentTimeMillis())) }; vm.message = t("Plan saved. You can change it any time.", "تم حفظ الخطة ويمكنك تعديلها في أي وقت."); program = null }
        }
    }
}

@Composable
private fun IdeaCard(x: WorkoutIdea, why: String?, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Column(modifier.press(onClick = onClick).clip(RoundedCornerShape(12.dp)).background(pal.card).padding(16.dp), Arrangement.spacedBy(8.dp)) {
        Badge(groupIcon(x.group), groupColor(x.group, pal), 40.dp)
        Text(x.name, style = Type.head)
        Soft("${minutesText(x.minutes)}${if (Lang.arabic) "، " else ", "}${x.equipment.label}", style = Type.note)
        why?.let { Text(it, style = Type.note.copy(fontWeight = FontWeight.SemiBold), color = pal.accent) }
    }

@Composable
private fun Rows(list: List<PlannedExercise>) {
    var info by remember { mutableStateOf<Exercise?>(null) }
    list.forEachIndexed { i, x -> if (i > 0) Divider(); val e = ExerciseLibrary[x.exerciseId]; RowItem(e?.name ?: x.exerciseId, sub = x.describe(), lead = { e?.let { MoveBadge(it) } }, trail = { Icon(Icons.Rounded.PlayCircle, t("How to", "الطريقة"), Modifier.size(24.dp), tint = pal.accent) }) { info = e } }
    info?.let { e -> HowTo(e) { info = null } }
}
@Composable private fun ExerciseRows(list: List<PlannedExercise>) = Group { Rows(list) }

@Composable
internal fun HowTo(e: Exercise, close: () -> Unit) = Sheet(close) { Explained(e) }

/** How an exercise is done: the moving figure, its key positions, and the words. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColumnScope.Explained(e: Exercise) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(12.dp)
    Column { Text(e.name, style = Type.title); Soft("${e.equipment.label}${if (Lang.arabic) "، " else ", "}${e.minLevel.label}") }
    MoveView(e, Modifier.fillMaxWidth().height(250.dp).clip(shape), back = pal.card)
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(12.dp).clip(CircleShape).background(muscleColor(pal))); Spacer(Modifier.width(8.dp)); Text(e.muscles, style = Type.sub) }
        Soft(t("Tap to pause", "اضغط للإيقاف"), style = Type.note)
    }
    val n = remember(e.id) { poseCount(context, e) }
    if (n > 1) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Section(t("Step by step", "خطوة بخطوة"))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            repeat(minOf(n, 4)) { i ->
                Box(Modifier.weight(1f).height(if (n > 2) 104.dp else 140.dp).clip(shape)) {
                    MoveStill(e, i, Modifier.fillMaxSize(), pal.card)
                    Box(Modifier.padding(8.dp).size(24.dp).clip(CircleShape).background(pal.fill), Alignment.Center) { Text("${i + 1}", style = Type.note) }
                }
            }
        }
    }
    Card { Text(e.how) }
}

@Composable
private fun IdeaSheet(vm: FitViewModel, x: WorkoutIdea, why: String?, close: () -> Unit) = Sheet(close) {
    Column { Text(x.name, style = Type.title); Soft(listOf(minutesText(x.minutes), x.equipment.label, x.level.label).joinToString(if (Lang.arabic) "، " else ", ")); why?.let { Text(it, style = Type.sub, color = pal.accent) } }
    ExerciseRows(x.exercises)
    MainButton(t("Start now", "ابدأ الآن"), icon = Icons.Rounded.PlayArrow, enabled = vm.data.draft == null) { close(); vm.startWorkout(x.toDay()) }
    MainButton(t("Add to my plan", "أضف إلى خطتي"), quiet = true, icon = Icons.Rounded.Add) {
        val plan = vm.data.trainingPlan ?: TrainingPlan(TrainingGoal.CUSTOM, x.level, x.equipment, x.minutes, emptyList(), System.currentTimeMillis(), t("My plan", "خطتي"))
        vm.update { it.copy(trainingPlan = plan.copy(days = plan.days + x.toDay(freeName(plan.days.map { d -> d.name }, x.en)))) }
        vm.message = t("Added to ${plan.label}", "تمت الإضافة إلى ${plan.label}"); close()
    }
}

private fun freeName(taken: List<String>, wanted: String): String = generateSequence(1) { it + 1 }.map { if (it == 1) wanted else "$wanted $it" }.first { it !in taken }

@Composable
fun IdeasScreen(vm: FitViewModel) {
    var idea by remember { mutableStateOf<WorkoutIdea?>(null) }
    var group by rememberSaveable { mutableStateOf<IdeaGroup?>(null) }
    Page(t("Workouts", "التمارين الجاهزة"), { vm.back() }) {
        Chips(listOf(t("All", "الكل")) + IdeaGroup.entries.map { it.label }, setOf(group?.label ?: t("All", "الكل"))) { n -> group = IdeaGroup.entries.firstOrNull { it.label == n } }
        IdeaGroup.entries.filter { group == null || it == group }.forEach { g ->
            Group(g.label) {
                WorkoutIdeas.all.filter { it.group == g }.forEachIndexed { i, x ->
                    if (i > 0) Divider(64.dp)
                    RowItem(x.name, sub = listOf(minutesText(x.minutes), x.equipment.label, x.level.label).joinToString(if (Lang.arabic) "، " else ", "), lead = { Badge(groupIcon(g), groupColor(g, pal), 36.dp) }, chevron = true) { idea = x }
                }
            }
        }
    }
    idea?.let { IdeaSheet(vm, it, null) { idea = null } }
}

@Composable
fun BuildPlanScreen(vm: FitViewModel) {
    val old = vm.data.trainingPlan
    var goal by rememberSaveable { mutableStateOf(old?.goal?.takeIf { it != TrainingGoal.CUSTOM } ?: when (vm.data.profile?.goal) { Goal.LOSE -> TrainingGoal.FAT_LOSS; Goal.GAIN -> TrainingGoal.MUSCLE; else -> TrainingGoal.GENERAL }) }
    var level by rememberSaveable { mutableStateOf(old?.level ?: Level.BEGINNER) }
    var equipment by rememberSaveable { mutableStateOf(old?.equipment ?: Equipment.NONE) }
    var days by rememberSaveable { mutableIntStateOf(old?.days?.size?.coerceIn(2, 6) ?: 3) }
    var minutes by rememberSaveable { mutableIntStateOf(old?.minutes?.let { m -> listOf(30, 45, 60).minBy { kotlin.math.abs(it - m) } } ?: 45) }
    Page(t("Plan for my goal", "خطة حسب هدفي"), { vm.back() }, bottom = {
        MainButton(t("Build plan", "إنشاء الخطة")) { vm.update { it.withActivePlan(TrainingPlanner.create(goal, level, equipment, days, minutes).copy(id = System.currentTimeMillis())) }; vm.back() }
    }) {
        Picks(t("What for?", "ما الهدف؟"), TrainingGoal.entries - TrainingGoal.CUSTOM, goal, { it.label }, { it.detail }) { goal = it }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Text(t("Experience", "الخبرة"), style = Type.head); Segments(Level.entries, level, { it.label }) { level = it } }
        Picks(t("Equipment", "المعدات"), Equipment.entries, equipment, { it.label }) { equipment = it }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Text(t("Days a week", "أيام في الأسبوع"), style = Type.head); Segments((2..6).toList(), days, { "$it" }) { days = it } }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Text(t("Minutes each time", "الدقائق في كل مرة"), style = Type.head); Segments(listOf(30, 45, 60), minutes, { "$it" }) { minutes = it } }
        Soft(t("Your past workouts are kept. Stop if something hurts, and check with a doctor first if you have an injury or a heart condition.", "تمارينك السابقة محفوظة. توقف إذا شعرت بألم، واستشر الطبيب أولًا إذا كانت لديك إصابة أو مشكلة في القلب."), Modifier.padding(horizontal = 16.dp), Type.note)
    }
}

/** The user's own plan: days, and in each day the exercises with sets and reps. Works on a copy until saved. */
@Composable
fun EditPlanScreen(vm: FitViewModel, first: TrainingPlan) {
    // The copy lives in the screen stack, so turning the phone does not lose it.
    var plan by remember { mutableStateOf(first) }
    val isNew = vm.data.trainingPlan?.id != first.id && vm.data.otherPlans.none { it.id == first.id }
    fun set(p: TrainingPlan) { plan = p; vm.replace(Screen.EditPlan(p)) }
    fun day(i: Int, change: (PlannedDay) -> PlannedDay) = set(plan.copy(days = plan.days.mapIndexed { k, d -> if (k == i) change(d) else d }))
    var picking by remember { mutableStateOf<Int?>(null) }
    var fromIdea by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val usable = plan.days.isNotEmpty() && plan.days.all { it.exercises.isNotEmpty() }
    Page(if (isNew) t("New plan", "خطة جديدة") else t("Edit plan", "تعديل الخطة"), { vm.back() }, bottom = {
        MainButton(t("Save plan", "حفظ الخطة"), enabled = usable) { vm.back(); vm.update { d -> d.withActivePlan(plan.copy(name = plan.name.trim().ifEmpty { if (plan.goal == TrainingGoal.CUSTOM) t("My plan", "خطتي") else "" })) }; vm.message = t("Plan saved", "تم حفظ الخطة") }
    }) {
        Group { TextRow(t("Name of the plan", "اسم الخطة"), plan.name) { set(plan.copy(name = it)) } }
        plan.days.forEachIndexed { i, d ->
            var name by remember(plan.id, plan.days.size, i) { mutableStateOf(d.label) }
            Group {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextRow(t("Name of the day", "اسم اليوم"), name, Modifier.weight(1f)) { n -> name = n; if (n.isNotBlank() && plan.days.withIndex().none { (k, x) -> k != i && x.name == n.trim() }) day(i) { it.copy(name = n.trim()) } }
                    RoundButton(Icons.Rounded.DeleteOutline, t("Delete ${d.label}", "حذف ${d.label}"), tint = pal.red) { set(plan.copy(days = plan.days.filterIndexed { k, _ -> k != i })) }
                    Spacer(Modifier.width(8.dp))
                }
                d.exercises.forEachIndexed { k, x -> Divider(); RowItem(ExerciseLibrary[x.exerciseId]?.name ?: x.exerciseId, sub = x.describe(), lead = { ExerciseLibrary[x.exerciseId]?.let { MoveBadge(it) } }, chevron = true) { editing = i to k } }
                Divider()
                RowItem(t("Add exercise", "إضافة تمرين"), color = pal.accent, lead = { Icon(Icons.Rounded.AddCircle, null, tint = pal.accent) }) { picking = i }
            }
        }
        Group {
            RowItem(t("Add an empty day", "إضافة يوم فارغ"), color = pal.accent, lead = { Icon(Icons.Rounded.AddCircle, null, tint = pal.accent) }) { set(plan.copy(days = plan.days + PlannedDay(freeName(plan.days.map { it.name }, t("Day ${plan.days.size + 1}", "اليوم ${plan.days.size + 1}")), emptyList()))) }
            Divider()
            RowItem(t("Add a ready workout", "إضافة تمرين جاهز"), sub = t("Such as calisthenics or leg day", "مثل كاليسثنكس أو يوم الأرجل"), color = pal.accent, lead = { Icon(Icons.Rounded.AddCircle, null, tint = pal.accent) }) { fromIdea = true }
        }
        if (!isNew) LinkButton(t("Delete this plan", "حذف هذه الخطة"), Modifier.fillMaxWidth(), color = pal.red) { vm.back(); vm.update { d -> d.copy(trainingPlan = d.trainingPlan?.takeIf { it.id != plan.id }, otherPlans = d.otherPlans.filter { it.id != plan.id }) } }
    }
    picking?.let { i -> ExercisePicker(plan.days[i].exercises.map { it.exerciseId }.toSet(), { picking = null }) { e -> day(i) { d -> d.copy(exercises = if (d.exercises.any { it.exerciseId == e.id }) d.exercises.filter { it.exerciseId != e.id } else d.exercises + default(e)) } } }
    editing?.let { (i, k) ->
        val x = plan.days.getOrNull(i)?.exercises?.getOrNull(k)
        if (x != null) DoseSheet(x, k > 0, k < plan.days[i].exercises.lastIndex, { editing = null },
            onMove = { by -> day(i) { d -> d.copy(exercises = d.exercises.toMutableList().apply { add(k + by, removeAt(k)) }) }; editing = i to k + by },
            onRemove = { day(i) { d -> d.copy(exercises = d.exercises.filterIndexed { n, _ -> n != k }) }; editing = null }) { n -> day(i) { d -> d.copy(exercises = d.exercises.mapIndexed { m, o -> if (m == k) n else o }) } }
    }
    if (fromIdea) Sheet({ fromIdea = false }) {
        Text(t("Ready workouts", "تمارين جاهزة"), style = Type.title)
        IdeaGroup.entries.forEach { g -> Group(g.label) { WorkoutIdeas.all.filter { it.group == g }.forEachIndexed { i, x -> if (i > 0) Divider(); RowItem(x.name, sub = "${minutesText(x.minutes)}${if (Lang.arabic) "، " else ", "}${x.equipment.label}", trail = { Icon(Icons.Rounded.Add, null, tint = pal.accent) }) { set(plan.copy(days = plan.days + x.toDay(freeName(plan.days.map { it.name }, x.en)))); fromIdea = false } } } }
    }
}

private fun default(e: Exercise) = when (e.measure) {
    Measure.MINUTES -> PlannedExercise(e.id, 1, 20, 30, 0)
    Measure.SECONDS -> PlannedExercise(e.id, 3, 20, 40, 45)
    Measure.REPS -> PlannedExercise(e.id, 3, 8, 12, 75)
}

@Composable
private fun DoseSheet(x: PlannedExercise, up: Boolean, down: Boolean, close: () -> Unit, onMove: (Int) -> Unit, onRemove: () -> Unit, onChange: (PlannedExercise) -> Unit) = Sheet(close) {
    val e = ExerciseLibrary[x.exerciseId] ?: return@Sheet
    val step = if (e.measure == Measure.REPS) 1 else 5
    MoveView(e, Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(12.dp)), back = pal.card)
    Column { Text(e.name, style = Type.title); Soft(e.how) }
    Group {
        @Composable fun line(label: String, value: String, minus: () -> Unit, plus: () -> Unit) = RowItem(label, trail = { Stepper(value, t("Less: $label", "أقل: $label"), t("More: $label", "أكثر: $label"), minus, plus) })
        val unit = when (e.measure) { Measure.REPS -> t("reps", "تكرارات"); Measure.SECONDS -> t("seconds", "ثوانٍ"); Measure.MINUTES -> t("minutes", "دقائق") }
        if (e.measure != Measure.MINUTES) { line(t("Sets", "المجموعات"), "${x.sets}", { onChange(x.copy(sets = (x.sets - 1).coerceAtLeast(1))) }, { onChange(x.copy(sets = (x.sets + 1).coerceAtMost(10))) }); Divider() }
        line(t("At least, $unit", "الحد الأدنى، $unit"), "${x.low}", { onChange(x.copy(low = (x.low - step).coerceAtLeast(1))) }, { (x.low + step).let { onChange(x.copy(low = it, high = maxOf(it, x.high))) } }); Divider()
        line(t("At most, $unit", "الحد الأقصى، $unit"), "${x.high}", { (x.high - step).coerceAtLeast(1).let { onChange(x.copy(high = it, low = minOf(it, x.low))) } }, { onChange(x.copy(high = x.high + step)) }); Divider()
        line(t("Rest, seconds", "الراحة، ثوانٍ"), "${x.restSec}", { onChange(x.copy(restSec = (x.restSec - 15).coerceAtLeast(0))) }, { onChange(x.copy(restSec = (x.restSec + 15).coerceAtMost(300))) })
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        MainButton(t("Move up", "للأعلى"), Modifier.weight(1f), up, Icons.Rounded.ArrowUpward, quiet = true) { onMove(-1) }
        MainButton(t("Move down", "للأسفل"), Modifier.weight(1f), down, Icons.Rounded.ArrowDownward, quiet = true) { onMove(1) }
    }
    MainButton(t("Done", "تم")) { close() }
    LinkButton(t("Remove exercise", "إزالة التمرين"), Modifier.fillMaxWidth(), color = pal.red) { onRemove() }
}

@Composable
private fun ExercisePicker(chosen: Set<String>, close: () -> Unit, onToggle: (Exercise) -> Unit) = Sheet(close) {
    var info by remember { mutableStateOf<Exercise?>(null) }
    info?.let { HowTo(it) { info = null } }
    var query by rememberSaveable { mutableStateOf("") }
    var gear by rememberSaveable { mutableStateOf<Equipment?>(null) }
    Text(t("Choose exercises", "اختر التمارين"), style = Type.title)
    TextRow(t("Search, such as pull-up", "ابحث، مثل عقلة"), query, search = true) { query = it }
    Chips(listOf(t("All", "الكل")) + Equipment.entries.map { it.label }, setOf(gear?.label ?: t("All", "الكل"))) { n -> gear = Equipment.entries.firstOrNull { it.label == n } }
    val list = ExerciseLibrary.all.filter { (gear == null || it.equipment == gear) && (query.isBlank() || it.matches(query)) }
    MainButton(t("Done, ${chosen.size} chosen", "تم، ${chosen.size} مختارة")) { close() }
    Pattern.entries.forEach { p ->
        val some = list.filter { it.pattern == p }
        if (some.isNotEmpty()) Group(p.label) {
            some.forEachIndexed { i, e -> if (i > 0) Divider(); RowItem(e.name, sub = "${e.muscles}${if (Lang.arabic) "، " else ", "}${e.equipment.label}", lead = { Box(Modifier.press { info = e }.semantics { contentDescription = t("How to: ${e.name}", "الطريقة: ${e.name}") }) { MoveBadge(e) } }, trail = { Icon(if (e.id in chosen) Icons.Rounded.CheckCircle else Icons.Rounded.AddCircleOutline, null, tint = pal.accent) }) { onToggle(e) } }
        }
    }
    if (list.isEmpty()) Empty(Icons.Rounded.SearchOff, t("Nothing found", "لا نتائج"), t("Try another word.", "جرّب كلمة أخرى."))
}

@Composable
fun WorkoutScreen(vm: FitViewModel) {
    val draft = vm.data.draft
    val day = vm.data.draftDay ?: vm.data.trainingPlan?.days?.firstOrNull { it.name == draft?.dayName }
    if (draft == null || day == null) {
        // This is also drawn while the page slides out after the last set, when the workout is already saved.
        LaunchedEffect(Unit) { if (vm.screen == Screen.WorkoutNow) { vm.update { it.copy(draft = null, draftDay = null) }; vm.back() } }
        return
    }
    val view = LocalView.current
    DisposableEffect(Unit) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val restUntil = Rest.until
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(restUntil) {
        // The alarm ends the rest and rings. This loop only draws the countdown, and tidies up if the alarm is late.
        while (restUntil > System.currentTimeMillis()) { now = System.currentTimeMillis(); delay(200) }
        now = System.currentTimeMillis()
        if (restUntil > 0) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); delay(3000); if (Rest.until == restUntil) Rest.over(context) }
    }
    // The timer is also shown outside the app, which needs permission from Android 13 on.
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) { if (Build.VERSION.SDK_INT >= 33 && !Notices.allowed(context)) ask.launch(Manifest.permission.POST_NOTIFICATIONS) }
    fun log(id: String, change: (List<SetLog>) -> List<SetLog>) = vm.update { d ->
        val w = d.draft ?: return@update d
        val sets = change(w.exercises.firstOrNull { it.exerciseId == id }?.sets.orEmpty())
        val others = w.exercises.filter { it.exerciseId != id }
        d.copy(draft = w.copy(exercises = if (sets.isEmpty()) others else others + ExerciseLog(id, sets)))
    }
    var discard by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<Exercise?>(null) }
    val done = day.exercises.sumOf { x -> minOf(x.sets, draft.exercises.firstOrNull { it.exerciseId == x.exerciseId }?.sets?.size ?: 0) }
    val all = day.exercises.sumOf { it.sets }.coerceAtLeast(1)
    Box {
        Page(day.label, { vm.back() }, above = t("$done of $all sets done", "$done من $all مجموعات مكتملة"), bottom = {
            MainButton(t("Finish workout", "إنهاء التمرين"), enabled = draft.exercises.isNotEmpty()) {
                val order = day.exercises.map { it.exerciseId }
                vm.update { d -> d.copy(draft = null, draftDay = null, workouts = d.workouts + draft.copy(exercises = draft.exercises.sortedBy { order.indexOf(it.exerciseId) }, durationMin = (nowMinute() - draft.durationMin).coerceIn(1, 300))) }
                vm.message = t("Workout saved", "تم حفظ التمرين"); Rest.stop(context); vm.tab(Screen.Home); vm.open(Screen.Workouts)
            }
        }) {
            Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(pal.fill)) { Box(Modifier.fillMaxWidth(done / all.toFloat()).fillMaxHeight().clip(CircleShape).background(pal.energy)) }
            day.exercises.forEach { x ->
                val e = ExerciseLibrary[x.exerciseId]
                if (e != null) key(x.exerciseId) {
                    val next = remember { Coach.target(x, e, vm.data.workouts, draft.easy) }
                    var kg by rememberSaveable { mutableStateOf(if (next.weightKg > 0) next.weightKg.short() else "") }
                    var amount by rememberSaveable { mutableStateOf(next.amount.toString()) }
                    val sets = draft.exercises.firstOrNull { it.exerciseId == x.exerciseId }?.sets.orEmpty()
                    val unit = when (e.measure) { Measure.REPS -> t("Reps", "تكرارات"); Measure.SECONDS -> t("Seconds", "ثوانٍ"); Measure.MINUTES -> t("Minutes", "دقائق") }
                    Group {
                        RowItem(e.name, sub = x.describe() + if (x.restSec > 0) t(", rest ${x.restSec} s", "، راحة ${x.restSec} ث") else "", lead = { MoveBadge(e, 60.dp) }, trail = {
                            Icon(if (sets.size >= x.sets) Icons.Rounded.CheckCircle else Icons.Rounded.PlayCircle, t("How to: ${e.name}", "الطريقة: ${e.name}"), tint = if (sets.size >= x.sets) pal.energy else pal.accent)
                        }) { info = e }
                        Text(next.advice, Modifier.padding(horizontal = 16.dp).padding(bottom = 10.dp), style = Type.sub, color = pal.accent)
                        sets.forEachIndexed { i, s ->
                            Divider()
                            RowItem(t("Set ${i + 1}", "المجموعة ${i + 1}"), value = (if (s.weightKg > 0) "${s.weightKg.short()} ${t("kg", "كغ")} × " else "") + "${s.amount}", trail = {
                                RoundButton(Icons.Rounded.Close, t("Remove set ${i + 1}", "إزالة المجموعة ${i + 1}"), tint = pal.soft, size = 28.dp) { log(x.exerciseId) { it.filterIndexed { k, _ -> k != i } } }
                            })
                        }
                        Divider()
                        if (e.measure == Measure.REPS && e.equipment.let { it == Equipment.DUMBBELLS || it == Equipment.GYM || x.exerciseId in weighted }) { NumberRow(if (e.equipment == Equipment.BAR) t("Extra weight", "وزن إضافي") else t("Weight", "الوزن"), kg, t("kg", "كغ")) { kg = it }; Divider() }
                        NumberRow(unit, amount, whole = true) { amount = it }
                        val n = amount.toIntOrNull() ?: 0
                        MainButton(if (sets.size >= x.sets) t("Log an extra set", "مجموعة إضافية") else t("Set ${sets.size + 1} done", "أنهيت المجموعة ${sets.size + 1}"), Modifier.padding(12.dp), enabled = n > 0, quiet = true, icon = Icons.Rounded.Check) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            log(x.exerciseId) { it + SetLog(n, kg.num() ?: 0.0) }
                            if (x.restSec > 0) Rest.start(context, x.restSec)
                        }
                    }
                }
            }
            if (draft.exercises.isNotEmpty()) Card { Text(t("How did it feel?", "كيف كان التمرين؟"), style = Type.head); Segments(Effort.entries, draft.effort, { it!!.label }) { f -> vm.update { d -> d.copy(draft = d.draft?.copy(effort = f)) } } }
            LinkButton(t("Discard workout", "إلغاء التمرين"), Modifier.fillMaxWidth(), color = pal.red) { discard = true }
        }
        if (restUntil > now) Row(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 12.dp).padding(bottom = 84.dp).fillMaxWidth().shadow(8.dp, RoundedCornerShape(16.dp)).clip(RoundedCornerShape(16.dp)).background(pal.fill).padding(horizontal = 14.dp, vertical = 10.dp),
            Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
        ) {
            val left = ((restUntil - now) / 1000 + 1).toInt()
            Ring(left / Rest.all.toFloat(), pal.steps, Modifier.size(56.dp), 5.dp, pal.stepsTrack) { Icon(Icons.Rounded.Timer, null, Modifier.size(22.dp), tint = pal.steps) }
            Column(Modifier.weight(1f)) { Text("%d:%02d".format(java.util.Locale.US, left / 60, left % 60), style = Type.number); Soft(t("Rest", "راحة"), style = Type.note) }
            Pill("−15") { Rest.add(context, -15) }
            Pill("+15") { Rest.add(context, 15) }
            LinkButton(t("Skip", "تخطي")) { Rest.stop(context) }
        }
    }
    info?.let { HowTo(it) { info = null } }
    if (discard) Ask(t("Discard this workout?", "إلغاء هذا التمرين؟"), t("The sets you logged today will be lost.", "ستفقد المجموعات التي سجلتها اليوم."), t("Discard", "إلغاء التمرين"), { Rest.stop(context); vm.back(); vm.update { it.copy(draft = null, draftDay = null) } }) { discard = false }
}

/** Bodyweight moves that people do with a belt or vest once they get easy. */
private val weighted = setOf("pullup", "chinup", "bar_dip")
