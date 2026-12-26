package app.offlinefit

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.offlinefit.core.*
import java.time.LocalDate

@Composable
fun ProfileForm(vm: FitViewModel, first: Boolean) {
    val p = vm.data.currentProfile
    var sex by rememberSaveable { mutableStateOf(p?.sex) }
    var age by rememberSaveable { mutableStateOf(p?.let { (vm.year - it.birthYear).toString() } ?: "") }
    var height by rememberSaveable { mutableStateOf(p?.heightCm?.short() ?: "") }
    var weight by rememberSaveable { mutableStateOf(p?.weightKg?.short() ?: "") }
    var activity by rememberSaveable { mutableStateOf(p?.activity ?: Activity.LIGHT) }
    var goal by rememberSaveable { mutableStateOf(p?.goal ?: Goal.MAINTAIN) }
    var rate by rememberSaveable { mutableDoubleStateOf(p?.weeklyRateKg ?: 0.5) }
    var target by rememberSaveable { mutableStateOf(p?.targetWeightKg?.short() ?: "") }
    var tried by rememberSaveable { mutableStateOf(false) }

    val ageOk = age.num()?.let { it in 13.0..100.0 } == true
    val heightOk = height.num()?.let { it in 120.0..230.0 } == true
    val weightOk = weight.num()?.let { it in 30.0..300.0 } == true
    val targetOk = goal == Goal.MAINTAIN || target.isBlank() || target.num()?.let { t ->
        t in 30.0..300.0 && weight.num()?.let { w -> if (goal == Goal.LOSE) t < w else t > w } != false
    } == true

    val body: @Composable ColumnScope.() -> Unit = {
        if (first) Muted("A few details to work out how much you should eat. Everything stays on this phone.")
        Panel {
            Text("About you", style = MaterialTheme.typography.titleMedium)
            Choices(Sex.entries, sex, { if (it == Sex.MALE) "Male" else "Female" }) { sex = it }
            if (tried && sex == null) Text("Pick one. The calorie formula differs by sex.", color = MaterialTheme.colorScheme.error)
            Muted("Height in cm, weight in kg")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField("Age", age, { age = it }, Modifier.weight(1f), tried && !ageOk, if (tried && !ageOk) "13 to 100" else null)
                NumberField("Height", height, { height = it }, Modifier.weight(1f), tried && !heightOk, if (tried && !heightOk) "120 to 230" else null, unit = "cm")
                NumberField("Weight", weight, { weight = it }, Modifier.weight(1f), tried && !weightOk, if (tried && !weightOk) "30 to 300" else null, unit = "kg")
            }
        }
        Panel {
            Text("Activity", style = MaterialTheme.typography.titleMedium)
            Activity.entries.forEach { a ->
                Row(Modifier.fillMaxWidth().selectable(a == activity, role = Role.RadioButton) { activity = a }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(a == activity, null)
                    Column(Modifier.padding(start = 12.dp)) { Text(a.label); Muted(a.detail) }
                }
            }
        }
        Panel {
            Text("Goal", style = MaterialTheme.typography.titleMedium)
            Choices(Goal.entries, goal, { it.label }) { goal = it }
            if (goal != Goal.MAINTAIN) {
                Text("Pace")
                Choices(listOf(0.25, 0.5, 0.75, 1.0).filter { goal == Goal.LOSE || it <= 0.5 }, rate, { "$it kg a week" }) { rate = it }
                NumberField("Target weight kg (optional)", target, { target = it }, Modifier.fillMaxWidth(), !targetOk,
                    if (!targetOk) (if (goal == Goal.LOSE) "Should be below your weight now" else "Should be above your weight now") else null)
            }
        }
        Button({
            tried = true
            val s = sex
            if (s != null && ageOk && heightOk && weightOk && targetOk) {
                val kg = weight.num()!!
                val np = Profile(s, vm.year - age.num()!!.toInt(), height.num()!!, kg, activity, goal,
                    if (goal == Goal.GAIN) minOf(rate, 0.5) else rate, target.num().takeIf { goal != Goal.MAINTAIN },
                    // A learned correction only holds while the activity level it was learned for does.
                    if (p?.activity == activity) p.kcalAdjustment else 0)
                vm.update { d -> d.copy(profile = np).let { if (d.currentProfile?.weightKg != kg) it.withWeighIn(WeighIn(vm.today, kg)) else it } }
                if (first) vm.tab(Screen.Plan) else vm.back()
            }
        }, Modifier.fillMaxWidth()) { Text(if (first) "Make my plan" else "Save") }
    }
    if (first) Surface { Box(Modifier.safeDrawingPadding()) { Page("Welcome", content = body) } } else Page("Your details", { vm.back() }, body)
}

@Composable
fun PlanScreen(vm: FitViewModel) {
    val profile = vm.data.currentProfile ?: return
    val plan = vm.plan ?: return
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let(vm::export) }
    var restore by remember { mutableStateOf<android.net.Uri?>(null) }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { restore = it }
    Page("My plan") {
        Panel {
            Muted(plan.goal.label + if (plan.goal != Goal.MAINTAIN) ", about ${"%.2f".format(java.util.Locale.US, kotlin.math.abs(plan.weeklyChangeKg))} kg a week" else "")
            Text("${plan.targetKcal.grouped()} kcal a day", style = MaterialTheme.typography.headlineSmall)
            Text("Protein ${plan.proteinG} g   Carbs ${plan.carbsG} g   Fat ${plan.fatG} g")
            plan.weeksToTarget?.let { w ->
                Muted("At this pace you reach ${profile.targetWeightKg?.short()} kg in about $w weeks, around ${LocalDate.now().plusWeeks(w.toLong()).let { "${it.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)} ${it.year}" }}.")
            }
            plan.notes.forEach { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
        }
        Panel {
            Text("How it is worked out", style = MaterialTheme.typography.titleMedium)
            Fact("Body mass index", plan.bmi.short())
            Fact("Energy at rest", "${plan.bmr.grouped()} kcal")
            Fact("To keep your weight", "${plan.maintenanceKcal.grouped()} kcal")
            if (profile.kcalAdjustment != 0) Fact("Learned from your weigh-ins", "%+d kcal".format(profile.kcalAdjustment))
            Muted("These are estimates from the Mifflin-St Jeor formula. Weigh in often and the Progress tab will suggest corrections. If you are pregnant or have a medical condition, ask a doctor first.")
        }
        OutlinedButton({ vm.open(Screen.EditProfile) }, Modifier.fillMaxWidth()) { Text("Change my details or goal") }
        Panel {
            Text("Backup", style = MaterialTheme.typography.titleMedium)
            Muted("Your data is only on this phone. Save a copy before you change phones or remove the app.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ save.launch("offline-fit-${LocalDate.now()}.json") }) { Text("Save backup") }
                OutlinedButton({ open.launch(arrayOf("application/json", "text/*", "application/octet-stream")) }) { Text("Restore") }
            }
        }
    }
    restore?.let { uri ->
        AlertDialog({ restore = null }, { TextButton({ vm.import(uri); restore = null }) { Text("Replace") } },
            dismissButton = { TextButton({ restore = null }) { Text("Cancel") } },
            title = { Text("Replace everything?") }, text = { Text("The backup replaces all food, weight and training data now in the app.") })
    }
}

@Composable
private fun Fact(name: String, value: String) = Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Muted(name); Text(value) }
