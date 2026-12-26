package app.offlinefit

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import app.offlinefit.core.*
import kotlinx.coroutines.delay

private fun PlannedExercise.describe(): String {
    val e = ExerciseLibrary[exerciseId]!!
    return when (e.measure) {
        Measure.MINUTES -> "$low to $high minutes"
        Measure.SECONDS -> "$sets sets of $low to $high seconds"
        Measure.REPS -> "$sets sets of $low to $high reps"
    } + if (restSec > 0) ", rest $restSec s" else ""
}

@Composable
fun TrainScreen(vm: FitViewModel) {
    val plan = vm.data.trainingPlan
    Page("Training") {
        if (plan == null) {
            Muted("Pick a goal and the app builds a weekly plan, then tells you when to add weight or reps.")
            Button({ vm.open(Screen.EditTraining) }, Modifier.fillMaxWidth()) { Text("Create a plan") }
            return@Page
        }
        Muted("${plan.goal.label}, ${plan.days.size} days a week, ${plan.equipment.label.lowercase()}, about ${plan.minutes} minutes")
        vm.data.draft?.let { d ->
            Panel {
                Text("${d.dayName} is not finished", style = MaterialTheme.typography.titleMedium)
                Button({ vm.open(Screen.WorkoutNow) }) { Text("Continue") }
            }
        }
        val next = vm.data.nextTrainingDay()
        plan.days.indices.map { (next + it) % plan.days.size }.forEach { i ->
            val day = plan.days[i]
            Panel {
                Text(if (i == next) "Next: ${day.name}" else day.name, style = MaterialTheme.typography.titleMedium)
                day.exercises.forEach { x -> Column { Text(ExerciseLibrary[x.exerciseId]!!.name); Muted(x.describe()) } }
                val start = { vm.update { it.copy(draft = Workout(vm.today, day.name, emptyList(), startedMinute())) }; vm.open(Screen.WorkoutNow) }
                if (vm.data.draft == null) { if (i == next) Button(start) { Text("Start") } else OutlinedButton(start) { Text("Start") } }
            }
        }
        OutlinedButton({ vm.open(Screen.EditTraining) }, Modifier.fillMaxWidth()) { Text("Make a different plan") }
    }
}

/** While a workout runs, durationMin holds the minute it started. Finishing replaces it with the length. */
private fun startedMinute() = (System.currentTimeMillis() / 60000).toInt()

@Composable
fun TrainingForm(vm: FitViewModel) {
    val old = vm.data.trainingPlan
    var goal by rememberSaveable { mutableStateOf(old?.goal ?: when (vm.data.profile?.goal) { Goal.LOSE -> TrainingGoal.FAT_LOSS; Goal.GAIN -> TrainingGoal.MUSCLE; else -> TrainingGoal.GENERAL }) }
    var level by rememberSaveable { mutableStateOf(old?.level ?: Level.BEGINNER) }
    var equipment by rememberSaveable { mutableStateOf(old?.equipment ?: Equipment.NONE) }
    var days by rememberSaveable { mutableIntStateOf(old?.days?.size ?: 3) }
    var minutes by rememberSaveable { mutableIntStateOf(old?.minutes ?: 45) }
    Page("New training plan", { vm.back() }) {
        Panel { Text("What for?", style = MaterialTheme.typography.titleMedium); Choices(TrainingGoal.entries, goal, { it.label }) { goal = it }; Muted(goal.detail) }
        Panel { Text("Experience", style = MaterialTheme.typography.titleMedium); Choices(Level.entries, level, { it.label }) { level = it } }
        Panel { Text("Equipment", style = MaterialTheme.typography.titleMedium); Choices(Equipment.entries, equipment, { it.label }) { equipment = it } }
        Panel {
            Text("Days a week", style = MaterialTheme.typography.titleMedium); Choices((2..6).toList(), days, { "$it" }) { days = it }
            Text("Minutes each time", style = MaterialTheme.typography.titleMedium); Choices(listOf(30, 45, 60), minutes, { "$it" }) { minutes = it }
        }
        Button({ vm.update { it.copy(trainingPlan = TrainingPlanner.create(goal, level, equipment, days, minutes)) }; vm.back() }, Modifier.fillMaxWidth()) { Text("Build plan") }
        Muted("Your past workouts are kept. Stop if something hurts, and check with a doctor first if you have an injury or a heart condition.")
    }
}

@Composable
fun WorkoutScreen(vm: FitViewModel) {
    val draft = vm.data.draft
    val day = vm.data.trainingPlan?.days?.firstOrNull { it.name == draft?.dayName }
    if (draft == null || day == null) { LaunchedEffect(Unit) { vm.update { it.copy(draft = null) }; vm.back() }; return }
    val view = LocalView.current
    DisposableEffect(Unit) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
    val haptic = LocalHapticFeedback.current
    var restUntil by rememberSaveable { mutableLongStateOf(0L) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(restUntil) {
        while (restUntil > System.currentTimeMillis()) { now = System.currentTimeMillis(); delay(250) }
        if (restUntil > 0) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); restUntil = 0 }
    }
    fun log(id: String, change: (List<SetLog>) -> List<SetLog>) = vm.update { d ->
        val w = d.draft ?: return@update d
        val sets = change(w.exercises.firstOrNull { it.exerciseId == id }?.sets.orEmpty())
        val others = w.exercises.filter { it.exerciseId != id }
        d.copy(draft = w.copy(exercises = if (sets.isEmpty()) others else others + ExerciseLog(id, sets)))
    }
    var discard by remember { mutableStateOf(false) }
    Column {
        if (restUntil > now) Surface(color = MaterialTheme.colorScheme.primaryContainer) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Rest ${((restUntil - now) / 1000 + 1)} s", style = MaterialTheme.typography.titleMedium); TextButton({ restUntil = 0; now = System.currentTimeMillis() }) { Text("Skip") }
            }
        }
        Page(day.name, { vm.back() }) {
            day.exercises.forEach { x ->
                key(x.exerciseId) {
                    val e = ExerciseLibrary[x.exerciseId]!!
                    val next = remember { Progression.next(x, e, vm.data.workouts) }
                    var kg by rememberSaveable { mutableStateOf(if (next.weightKg > 0) next.weightKg.short() else "") }
                    var amount by rememberSaveable { mutableStateOf(next.amount.toString()) }
                    val sets = draft.exercises.firstOrNull { it.exerciseId == x.exerciseId }?.sets.orEmpty()
                    val unit = when (e.measure) { Measure.REPS -> "Reps"; Measure.SECONDS -> "Seconds"; Measure.MINUTES -> "Minutes" }
                    Panel {
                        Text(e.name, style = MaterialTheme.typography.titleMedium)
                        Muted("${x.describe()}. ${e.muscles}.")
                        Muted(e.how)
                        Text(next.advice, color = MaterialTheme.colorScheme.primary)
                        sets.forEachIndexed { i, s ->
                            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                Text("Set ${i + 1}: " + (if (s.weightKg > 0) "${s.weightKg.short()} kg x " else "") + "${s.amount} ${unit.lowercase()}")
                                IconButton({ log(x.exerciseId) { it.filterIndexed { k, _ -> k != i } } }) { Icon(Icons.Default.Close, "Remove set ${i + 1}") }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (e.equipment != Equipment.NONE && e.measure == Measure.REPS) NumberField("Kg", kg, { kg = it }, Modifier.weight(1f))
                            NumberField(unit, amount, { amount = it }, Modifier.weight(1f))
                            val n = amount.num()?.toInt() ?: 0
                            Button({ log(x.exerciseId) { it + SetLog(n, kg.num() ?: 0.0) }; if (x.restSec > 0) { now = System.currentTimeMillis(); restUntil = now + x.restSec * 1000L } }, enabled = n > 0) {
                                Text(if (sets.size >= x.sets) "Extra set" else "Done")
                            }
                        }
                    }
                }
            }
            Button({
                val order = day.exercises.map { it.exerciseId }
                vm.update { d -> d.copy(draft = null, workouts = d.workouts + draft.copy(exercises = draft.exercises.sortedBy { order.indexOf(it.exerciseId) }, durationMin = (startedMinute() - draft.durationMin).coerceIn(1, 300))) }
                vm.message = "Workout saved"; vm.tab(Screen.Progress)
            }, Modifier.fillMaxWidth(), enabled = draft.exercises.isNotEmpty()) { Text("Finish workout") }
            TextButton({ discard = true }, Modifier.fillMaxWidth()) { Text("Discard workout") }
        }
    }
    if (discard) AlertDialog({ discard = false }, { TextButton({ discard = false; vm.back(); vm.update { it.copy(draft = null) } }) { Text("Discard") } },
        dismissButton = { TextButton({ discard = false }) { Text("Keep") } }, title = { Text("Discard this workout?") }, text = { Text("The sets you logged today will be lost.") })
}
