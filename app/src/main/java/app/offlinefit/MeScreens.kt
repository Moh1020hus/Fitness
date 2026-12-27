package app.offlinefit

import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.offlinefit.core.*

@Composable
fun LanguageSwitch(vm: FitViewModel) = Segments(listOf(false, true), Lang.arabic, { if (it) "العربية" else "English" }) { ar -> vm.update { it.copy(language = if (ar) "ar" else "en") } }

@Composable
fun MeScreen(vm: FitViewModel) {
    val p = vm.data.currentProfile ?: return
    val plan = vm.plan ?: return
    Page(t("Profile", "الملف الشخصي"), end = 96.dp) {
        FitCard(t("My plan", "خطتي"), plan.goal.label, onOpen = { if (vm.data.program != null) vm.tab(Screen.Strategy) else vm.open(Screen.EditProfile) }) {
            BigNumber(plan.targetKcal.grouped(), t("kcal a day", "سعرة في اليوم"))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf(Triple(t("Protein", "بروتين"), plan.proteinG, pal.protein), Triple(t("Carbs", "كربوهيدرات"), plan.carbsG, pal.carbs), Triple(t("Fat", "دهون"), plan.fatG, pal.fat)).forEach { (l, g, c) ->
                    Column(Modifier.weight(1f)) { Text("$g $gram", style = Type.head, color = pal.text); Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) { Dot(c); Soft(l, style = Type.note) } }
                }
            }
            plan.weeksToTarget?.let { w -> p.targetWeightKg?.let { goal -> Soft(t("About $w weeks to ${goal.short()} kg at this pace.", "حوالي $w أسبوعًا للوصول إلى ${goal.short()} كغ بهذه السرعة.")) } }
            plan.notes.forEach { Text(it, style = Type.sub, color = pal.orange) }
        }
        Private(vm, t("Your body", "جسمك")) { Group(t("Your body", "جسمك"), t("Estimates from the Mifflin-St Jeor formula. They are not medical advice.", "تقديرات وفق معادلة ميفلين سانت جيور، وليست نصيحة طبية.")) {
            RowItem(t("Weight", "الوزن"), value = "${p.weightKg.short()} ${t("kg", "كغ")}"); Divider()
            RowItem(t("Height", "الطول"), value = "${p.heightCm.short()} ${t("cm", "سم")}"); Divider()
            RowItem(t("Body mass index", "مؤشر كتلة الجسم"), value = plan.bmi.short()); Divider()
            RowItem(t("You burn about", "تحرق حوالي"), value = "${plan.maintenanceKcal.grouped()} $kcalUnit"); Divider()
            RowItem(t("Change my details", "تعديل بياناتي"), color = pal.accent, chevron = true) { vm.open(Screen.EditProfile) }
        } }
        Group(t("Follow", "المتابعة")) {
            RowItem(t("Body and measurements", "الجسم والقياسات"), lead = { Badge(Icons.Rounded.Accessibility, pal.energy) }, chevron = true) { vm.open(Screen.Body) }; Divider(64.dp)
            RowItem(t("Nutrition", "التغذية"), lead = { Badge(Icons.Rounded.PieChart, pal.fat) }, chevron = true) { vm.open(Screen.NutritionPage) }; Divider(64.dp)
            RowItem(t("Progress photos", "صور التقدم"), lead = { Badge(Icons.Rounded.PhotoLibrary, pal.protein) }, chevron = true) { vm.open(Screen.Photos) }; Divider(64.dp)
            RowItem(t("Change the home page", "تعديل الصفحة الرئيسية"), lead = { Badge(Icons.Rounded.Tune, pal.accent) }, chevron = true) { vm.open(Screen.EditHome) }
        }
        Group(t("Goals and habits", "الأهداف والعادات")) {
            RowItem(t("Steps and activity", "الخطوات والنشاط"), value = if (vm.data.followActivity) t("On", "مفعل") else null, lead = { Badge(Icons.AutoMirrored.Rounded.DirectionsWalk, pal.steps) }, chevron = true) { vm.open(Screen.StepsPage) }; Divider(64.dp)
            RowItem(t("Reminders", "التذكيرات"), value = vm.data.reminders.count { it.on }.takeIf { it > 0 }?.toString(), lead = { Badge(Icons.Rounded.Notifications, pal.fat) }, chevron = true) { vm.open(Screen.RemindersPage) }; Divider(64.dp)
            RowItem(t("My meals", "وجباتي"), value = "${vm.data.savedMeals.size}", lead = { Badge(Icons.Rounded.RamenDining, pal.energy) }, chevron = true) { vm.open(Screen.Meals) }; Divider(64.dp)
            RowItem(t("Week of meals", "وجبات الأسبوع"), lead = { Badge(Icons.Rounded.CalendarMonth, pal.steps) }, chevron = true) { vm.open(Screen.WeekMeals) }; Divider(64.dp)
            RowItem(t("Training coach", "مدرب التمرين"), lead = { Badge(Icons.Rounded.FitnessCenter, pal.protein) }, chevron = true) { vm.open(Screen.Coach) }; Divider(64.dp)
            RowItem(t("Ramadan", "رمضان"), value = if (vm.data.fasting?.let { it.on && it.end >= vm.today } == true) t("On", "مفعل") else null, lead = { Badge(Icons.Rounded.DarkMode, pal.carbs) }, chevron = true) { vm.open(Screen.FastingPage) }; Divider(64.dp)
            RowItem(t("Water a day", "الماء يوميًا"), lead = { Badge(Icons.Rounded.WaterDrop, pal.steps) }, trail = { Stepper(litres(vm.data.waterGoal), t("Lower water goal", "هدف ماء أقل"), t("Higher water goal", "هدف ماء أعلى"), { vm.update { it.copy(waterGoal = (it.waterGoal - 250).coerceAtLeast(500)) } }, { vm.update { it.copy(waterGoal = (it.waterGoal + 250).coerceAtMost(6000)) } }) })
        }
        Group("Language / اللغة") { Column(Modifier.padding(12.dp)) { LanguageSwitch(vm) } }
        Group(t("Look", "المظهر")) { Column(Modifier.padding(12.dp)) { Segments(Look.entries, vm.data.look, { when (it) { Look.DARK -> t("Dark", "داكن"); Look.LIGHT -> t("Light", "فاتح"); Look.PHONE -> t("Like the phone", "مثل الهاتف") } }) { l -> vm.update { it.copy(look = l) } } } }
        Group(t("Your data", "بياناتك"), t("The app has no internet access. Your data leaves this phone only in a backup that you save or send.", "لا يملك التطبيق صلاحية الإنترنت، ولا تغادر بياناتك الهاتف إلا في نسخة احتياطية تحفظها أو ترسلها.")) {
            RowItem(t("Food history", "سجل الأطعمة"), value = "${vm.data.history.size}", lead = { Badge(Icons.Rounded.History, pal.carbs) }, chevron = true) { vm.open(Screen.History) }; Divider(64.dp)
            RowItem(t("Backup", "النسخ الاحتياطي"), value = if (vm.backups.folder != null) t("Every day", "يوميًا") else t("Off", "متوقف"), lead = { Badge(Icons.Rounded.Backup, pal.energy) }, chevron = true) { vm.open(Screen.BackupPage) }; Divider(64.dp)
            RowItem(t("App lock", "قفل التطبيق"), value = when (vm.data.lock) { Lock.OFF -> t("Off", "متوقف"); Lock.BODY -> t("Body data", "بيانات الجسم"); Lock.APP -> t("Whole app", "التطبيق كله") }, lead = { Badge(Icons.Rounded.Fingerprint, pal.fat) }, chevron = true) { vm.open(Screen.LockPage) }
        }
        Soft(t("Packaged products: Open Food Facts, Open Database License. Food data: USDA FoodData Central. Photo model: SigLIP 2 by Google. Arabic text: PaddleOCR. All included in the app.", "المنتجات المعبأة: Open Food Facts برخصة ODbL. بيانات الأطعمة: USDA FoodData Central. نموذج الصور: SigLIP 2 من Google. النص العربي: PaddleOCR. كلها داخل التطبيق."), Modifier.fillMaxWidth().padding(horizontal = 16.dp), Type.note, TextAlign.Center)
    }
}

@Composable
private fun Dot(c: androidx.compose.ui.graphics.Color) = Box(Modifier.padding(end = 5.dp).size(8.dp)) { androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) { drawCircle(c) } }

@Composable
fun ProfileForm(vm: FitViewModel, first: Boolean) {
    val old = vm.data.currentProfile
    var sex by rememberSaveable { mutableStateOf(old?.sex ?: Sex.MALE) }
    var age by rememberSaveable { mutableStateOf(old?.let { (vm.year - it.birthYear).toString() }.orEmpty()) }
    var height by rememberSaveable { mutableStateOf(old?.heightCm?.short().orEmpty()) }
    var weight by rememberSaveable { mutableStateOf(old?.weightKg?.short().orEmpty()) }
    var activity by rememberSaveable { mutableStateOf(old?.activity ?: Activity.LIGHT) }
    var goal by rememberSaveable { mutableStateOf(old?.goal ?: Goal.LOSE) }
    var rate by rememberSaveable { mutableDoubleStateOf(old?.weeklyRateKg ?: 0.5) }
    var target by rememberSaveable { mutableStateOf(old?.targetWeightKg?.short().orEmpty()) }
    val a = age.toIntOrNull(); val h = height.num(); val w = weight.num()
    val ok = a != null && a in 13..100 && h != null && h in 120.0..230.0 && w != null && w in 30.0..300.0
    Page(if (first) t("Welcome", "أهلًا بك") else t("Your details", "بياناتك"), if (first) null else ({ vm.back() }), bottom = {
        MainButton(if (first) t("Make my plan", "أنشئ خطتي") else t("Save", "حفظ"), enabled = ok) {
            val keep = vm.data.profile
            // A weight typed here counts as today's weigh-in, so the plan and the chart agree.
            vm.update { d ->
                val wish = target.num().takeIf { goal != Goal.MAINTAIN && it != null && it in 30.0..300.0 }
                d.copy(profile = Profile(sex, vm.year - a!!, h!!, w!!, activity, goal, rate, wish, if (keep?.goal == goal) keep.kcalAdjustment else 0))
                    .let { if (w != old?.weightKg) it.withWeighIn(WeighIn(vm.today, w)) else it }
                    .let { if (it.program == null && (first || old?.goal != goal || old.targetWeightKg != wish)) it.withGoal(GoalRecord(vm.today, w, goal, wish)) else it }
            }
            if (!first) vm.back()
        }
    }) {
        if (first) { Soft(t("A few details and you get a daily calorie and protein target. Everything stays on this phone.", "بضع معلومات وستحصل على هدف يومي للسعرات والبروتين. كل شيء يبقى على هذا الهاتف."), Modifier.padding(horizontal = 4.dp), Type.body); LanguageSwitch(vm); val restore = restoring(vm, false); LinkButton(t("I have a backup", "لدي نسخة احتياطية"), Modifier.fillMaxWidth()) { restore() } }
        Segments(Sex.entries, sex, { if (it == Sex.MALE) t("Male", "ذكر") else t("Female", "أنثى") }) { sex = it }
        Group(note = if (!ok && (age + height + weight).isNotEmpty()) t("Age 13 to 100, height 120 to 230 cm, weight 30 to 300 kg.", "العمر من 13 إلى 100، الطول من 120 إلى 230 سم، الوزن من 30 إلى 300 كغ.") else null) {
            NumberRow(t("Age", "العمر"), age, t("years", "سنة"), age.isNotEmpty() && (a == null || a !in 13..100), whole = true) { age = it }; Divider()
            NumberRow(t("Height", "الطول"), height, t("cm", "سم"), height.isNotEmpty() && (h == null || h !in 120.0..230.0)) { height = it }; Divider()
            NumberRow(t("Weight", "الوزن"), weight, t("kg", "كغ"), weight.isNotEmpty() && (w == null || w !in 30.0..300.0)) { weight = it }
        }
        val here = vm.data.program == null
        if (!here) Group { RowItem(t("Goal and program", "الهدف والبرنامج"), sub = t("On the Strategy page", "في صفحة الخطة"), chevron = true) { vm.tab(Screen.Strategy) } }
        if (here) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Text(t("Goal", "الهدف"), style = Type.title); Segments(Goal.entries, goal, { when (it) { Goal.LOSE -> t("Lose", "إنقاص"); Goal.MAINTAIN -> t("Maintain", "ثبات"); Goal.GAIN -> t("Gain", "زيادة") } }) { goal = it } }
        if (here && goal != Goal.MAINTAIN) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(t("Pace, kg a week", "السرعة، كغ في الأسبوع"), style = Type.head)
            Segments(if (goal == Goal.LOSE) listOf(0.25, 0.5, 0.75, 1.0) else listOf(0.15, 0.25, 0.5), rate, { "$it" }) { rate = it }
            Group { NumberRow(t("Target weight", "الوزن المستهدف"), target, t("kg", "كغ")) { target = it } }
        }
        LaunchedEffect(goal) { if (goal == Goal.GAIN && rate > 0.5) rate = 0.25; if (goal == Goal.LOSE && rate < 0.25) rate = 0.5 }
        Picks(t("How active are you?", "ما مدى نشاطك؟"), Activity.entries, activity, { it.label }, { it.detail }) { activity = it }
    }
}
