package app.offlinefit

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.offlinefit.core.*

@Composable private fun color(m: CoachMove) = when (m) { CoachMove.WEIGHT -> pal.energy; CoachMove.REPS -> pal.steps; CoachMove.LESS -> pal.orange; CoachMove.STUCK -> pal.protein; CoachMove.START -> pal.soft }
private fun icon(m: CoachMove) = when (m) { CoachMove.WEIGHT -> Icons.Rounded.FitnessCenter; CoachMove.REPS -> Icons.AutoMirrored.Rounded.TrendingUp; CoachMove.LESS -> Icons.Rounded.ArrowDownward; CoachMove.STUCK -> Icons.Rounded.Shuffle; CoachMove.START -> Icons.Rounded.PlayArrow }
private fun aim(a: Advice) = (if (a.next.weightKg > 0) "${a.next.weightKg.short()} $kg × " else "") + "${a.next.amount}" + when (a.exercise.measure) { Measure.REPS -> ""; Measure.SECONDS -> t(" s", " ث"); Measure.MINUTES -> t(" min", " د") }

/** What to do next in every exercise of the plan, most useful first. */
@Composable
fun CoachScreen(vm: FitViewModel) {
    val plan = vm.data.trainingPlan
    val list = remember(vm.data.workouts, plan, Lang.arabic) { plan?.let { Coach.advise(it, vm.data.workouts) }.orEmpty() }
    var info by remember { mutableStateOf<Exercise?>(null) }
    Page(t("Training coach", "مدرب التمرين"), { vm.back() }) {
        EasyWeek(vm)
        if (list.isEmpty()) Empty(Icons.Rounded.FitnessCenter, t("No plan yet", "لا توجد خطة بعد"), t("Make a training plan first. The coach then follows every exercise in it.", "أنشئ خطة تدريب أولًا، ثم يتابع المدرب كل تمرين فيها."))
        CoachMove.entries.forEach { m -> val some = list.filter { it.move == m }; if (some.isNotEmpty()) Group(m.label) { some.forEachIndexed { i, a ->
            if (i > 0) Divider(68.dp)
            RowItem(a.exercise.name, sub = a.next.advice + (a.gain?.takeIf { it != 0 }?.let { " " + t("${signed(it.toDouble(), 0, "%")} over your last workouts.", "${signed(it.toDouble(), 0, "%")} خلال تمارينك الأخيرة.") } ?: ""), value = aim(a), lead = { Badge(icon(m), color(m), 40.dp) }) { info = a.exercise }
        } } }
        val weeks = Coach.hardWeeks(vm.data.workouts, vm.today)
        if (weeks > 0) Card { Text(t("$weeks weeks of training in a row", "$weeks أسابيع تدريب متتالية"), style = Type.head); Soft(t("After about six weeks, or when you get weaker, the coach suggests an easier week. Muscles grow while they rest.", "بعد نحو ستة أسابيع أو عندما تضعف قوتك يقترح المدرب أسبوعًا أخف. فالعضلات تنمو أثناء الراحة.")) }
        if (list.isNotEmpty() && !Coach.resting(vm.data, vm.today)) LinkButton(t("Start an easy week now", "ابدأ أسبوعًا خفيفًا الآن"), Modifier.fillMaxWidth()) { vm.easyWeek(true) }
        Soft(t("General training rules, not medical advice. Stop if something hurts.", "قواعد تدريب عامة وليست نصيحة طبية. توقف إذا شعرت بألم."), Modifier.fillMaxWidth(), Type.note, TextAlign.Center)
    }
    info?.let { HowTo(it) { info = null } }
}

/** The offer of an easier week, or the running one. */
@Composable
fun EasyWeek(vm: FitViewModel) {
    val d = vm.data
    val why = remember(d.workouts, d.easyWeek, vm.today, Lang.arabic) { Coach.needsRest(d, vm.today) }
    val skip = "rest-${monday(vm.today)}"
    if (Coach.resting(d, vm.today)) FitCard(t("Easy week", "أسبوع خفيف"), t("Until ${shortDate(Coach.endOfRest(d)!!)}", "حتى ${shortDate(Coach.endOfRest(d)!!)}")) {
        Soft(t("Fewer sets and about 15% less weight. These workouts do not count against your progress.", "مجموعات أقل ووزن أقل بنحو 15٪. لا تؤثر هذه التمارين على تقدمك.")); CardLink(t("End it now", "إنهاؤه الآن")) { vm.easyWeek(false) }
    } else if (why != null && skip !in d.hidden) FitCard(t("Time for an easier week", "حان وقت أسبوع أخف"), onHide = { vm.hide(skip) }) {
        Text(why); Soft(t("Train as usual, but with fewer sets and lighter weights for seven days.", "تدرب كالمعتاد لكن بمجموعات أقل وأوزان أخف لسبعة أيام.")); CardLink(t("Start an easy week", "ابدأ أسبوعًا خفيفًا")) { vm.easyWeek(true) }
    }
}

/** The short version for the Training page. */
@Composable
fun CoachCard(vm: FitViewModel) {
    val plan = vm.data.trainingPlan ?: return
    val list = remember(vm.data.workouts, plan, Lang.arabic) { Coach.advise(plan, vm.data.workouts) }
    if (vm.data.workouts.isEmpty() || list.all { it.move == CoachMove.START }) return
    FitCard(t("Training coach", "مدرب التمرين"), t("For your next workouts", "لتمارينك القادمة"), onOpen = { vm.open(Screen.Coach) }) {
        list.filter { it.move != CoachMove.START }.take(3).forEach { a -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Badge(icon(a.move), color(a.move), 36.dp)
            Column(Modifier.weight(1f)) { Text(a.exercise.name, maxLines = 1); Text(a.move.label, style = Type.note, color = color(a.move)) }
            Soft(aim(a), style = Type.body)
        } }
    }
}
