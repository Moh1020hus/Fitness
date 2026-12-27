package app.offlinefit

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewModelScope
import app.offlinefit.core.Lock
import app.offlinefit.core.Look
import app.offlinefit.core.t
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : Unlocking() {
    private val vm: FitViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) go(intent)
        setContent {
            val dark = when (vm.data.look) { Look.DARK -> true; Look.LIGHT -> false; Look.PHONE -> isSystemInDarkTheme() }
            // The clock and battery signs follow the look of the app, not of the phone.
            LaunchedEffect(dark) { SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { dark }.let { enableEdgeToEdge(it, it) } }
            // The list of recent apps must not show what is locked.
            val hide = vm.data.lock == Lock.APP || vm.data.lock == Lock.BODY && vm.screen.isPrivate
            LaunchedEffect(hide) { if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(!hide) else if (hide) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
            FitTheme(vm.arabic, dark) { Gate(vm, shut(vm, Lock.APP)) { FitApp(vm) } }
        }
    }

    override fun onStart() { super.onStart(); Guard.comeBack(vm.data.lockAfter) }
    override fun onStop() { super.onStop(); if (!isChangingConfigurations) Guard.leave() }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); go(intent) }

    /** Opened from a notification or the widget. */
    private fun go(i: Intent) {
        if (vm.data.profile == null) return
        when (i.getStringExtra(OPEN)) {
            "diary" -> vm.diary(vm.today)
            "train" -> vm.tab(Screen.Train)
            "weight" -> { vm.tab(Screen.Home); vm.open(Screen.Weight) }
            "workout" -> if (vm.data.draft != null && vm.screen != Screen.WorkoutNow) { vm.tab(Screen.Train); vm.open(Screen.WorkoutNow) }
            "check" -> { vm.tab(Screen.Strategy); if (vm.checkDue) vm.open(Screen.CheckIn) }
            "home" -> vm.tab(Screen.Home)
        }
    }
}

@Composable
fun FitApp(vm: FitViewModel) {
    // A new language redraws everything.
    key(vm.arabic) { if (vm.data.profile == null) Box(Modifier.imePadding()) { ProfileForm(vm, first = true) } else Screens(vm) }
}

@Composable
private fun Screens(vm: FitViewModel) {
    BackHandler(vm.stack.size > 1) { vm.back() }
    BackHandler(vm.stack.size == 1 && vm.screen != Screen.Home) { vm.tab(Screen.Home) }
    // Steps from a watch arrive while the app is closed.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.steps.listen(); vm.viewModelScope.launch { vm.steps.sync() }; vm.viewModelScope.launch { vm.backups.auto() } }
    Column(Modifier.fillMaxSize().background(pal.page)) { Box(Modifier.weight(1f).fillMaxWidth()) {
        val depth = vm.stack.size
        var before by remember { mutableIntStateOf(depth) }
        val deeper = depth >= before
        SideEffect { before = depth }
        AnimatedContent(
            // Changes inside one screen, such as another scan mode, must not replay the entrance.
            vm.screen, Modifier.fillMaxSize().imePadding(), contentKey = { it::class },
            transitionSpec = {
                if (depth == 1 && deeper) fadeIn(tween(160)) togetherWith fadeOut(tween(120))
                else if (deeper) (slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(280)) + fadeIn(tween(200))) togetherWith fadeOut(tween(200))
                else fadeIn(tween(200)) togetherWith (slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(260)) + fadeOut(tween(220)))
            }, label = "screen",
        ) { s -> val own = shut(vm, Lock.BODY) && s.isPrivate; Gate(vm, own, { vm.back() }) {
            when (s) {
                Screen.Home -> HomeScreen(vm)
                Screen.Journal -> JournalScreen(vm)
                Screen.Strategy -> StrategyScreen(vm)
                is Screen.Setup -> SetupScreen(vm, s.mode)
                is Screen.ProgramReady -> ReadyScreen(vm, s.new)
                Screen.FirstDays -> FirstDaysScreen(vm)
                Screen.CheckIn -> CheckInScreen(vm)
                Screen.GoalPage -> GoalScreen(vm)
                Screen.BurnPage -> BurnScreen(vm)
                Screen.WeighDays -> WeighDaysScreen(vm)
                Screen.FoodDays -> FoodDaysScreen(vm)
                Screen.Body -> BodyScreen(vm)
                Screen.BodyOverview -> BodyOverviewScreen(vm)
                Screen.BodyFatPage -> BodyFatScreen(vm)
                is Screen.SizePage -> SizeScreen(vm, s.part)
                Screen.Photos -> PhotosScreen(vm)
                Screen.NutritionPage -> NutritionScreen(vm)
                is Screen.NutrientPage -> NutrientScreen(vm, s.what)
                Screen.EditHome -> EditHomeScreen(vm)
                Screen.Train -> TrainScreen(vm)
                Screen.Me -> MeScreen(vm)
                Screen.Diary -> DiaryScreen(vm)
                Screen.Calories -> CaloriesScreen(vm)
                Screen.Weight -> WeightScreen(vm)
                Screen.StepsPage -> StepsScreen(vm)
                Screen.Workouts -> WorkoutsScreen(vm)
                Screen.RemindersPage -> RemindersScreen(vm)
                Screen.Meals -> MealsScreen(vm)
                is Screen.EditMeal -> EditMealScreen(vm, s.meal)
                Screen.EditProfile -> ProfileForm(vm, first = false)
                Screen.History -> HistoryScreen(vm)
                is Screen.AddFood -> AddFoodScreen(vm, s.meal, s.day)
                is Screen.Scan -> ScanScreen(vm, s)
                Screen.BuildPlan -> BuildPlanScreen(vm)
                Screen.Ideas -> IdeasScreen(vm)
                is Screen.EditPlan -> EditPlanScreen(vm, s.plan)
                Screen.WorkoutNow -> WorkoutScreen(vm)
                Screen.Compare -> CompareScreen(vm)
                Screen.WeekMeals -> WeekMealsScreen(vm)
                Screen.ShoppingPage -> ShoppingScreen(vm)
                Screen.FastingPage -> FastingScreen(vm)
                Screen.Coach -> CoachScreen(vm)
                Screen.BackupPage -> BackupScreen(vm)
                Screen.LockPage -> LockScreen(vm)
            }}
        }
        if (vm.stack.size == 1) PlusMenu(vm)
        Notice(vm, Modifier.align(Alignment.BottomCenter))
    }
        if (vm.stack.size == 1) TabBar(vm)
    }
}

@Composable
private fun TabBar(vm: FitViewModel) = Row(Modifier.fillMaxWidth().background(pal.bar).navigationBarsPadding().height(64.dp), verticalAlignment = Alignment.CenterVertically) {
    Tab(vm, Screen.Home, t("Home", "الرئيسية"), Icons.Rounded.DonutLarge)
    Tab(vm, Screen.Journal, t("Journal", "اليوميات"), Icons.AutoMirrored.Outlined.Assignment)
    Tab(vm, Screen.Strategy, t("Strategy", "الخطة"), Icons.Rounded.TrackChanges)
    Tab(vm, Screen.Train, t("Training", "التدريب"), Icons.Rounded.FitnessCenter)
    Tab(vm, Screen.Me, t("Profile", "الملف"), Icons.Outlined.Person)
}

/** Only the page that is open has its name under the icon. */
@Composable
private fun RowScope.Tab(vm: FitViewModel, s: Screen, label: String, icon: ImageVector) {
    val on = vm.screen == s
    Column(Modifier.weight(1f).fillMaxHeight().press(role = Role.Tab) { vm.tab(s) }.semantics { selected = on; if (!on) contentDescription = label }, Arrangement.spacedBy(3.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Icon(icon, null, Modifier.size(24.dp), tint = if (on) pal.accent else pal.soft)
        if (on) Text(label, style = Type.note, color = pal.accent, maxLines = 1)
    }
}

/** The round plus button. It opens what people add most, each with its name beside it. */
@Composable
private fun BoxScope.PlusMenu(vm: FitViewModel) {
    var open by remember { mutableStateOf(false) }
    BackHandler(open) { open = false }
    AnimatedVisibility(open, enter = fadeIn(tween(120)), exit = fadeOut(tween(120))) {
        Box(Modifier.fillMaxSize().background(pal.page.copy(alpha = 0.92f)).clickable(remember { MutableInteractionSource() }, null) { open = false })
    }
    Column(Modifier.align(Alignment.BottomEnd).padding(16.dp), Arrangement.spacedBy(16.dp), Alignment.End) {
        AnimatedVisibility(open, enter = fadeIn(tween(160)) + slideInVertically { it / 6 }, exit = fadeOut(tween(100))) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.End) {
                fun go(what: () -> Unit) = { open = false; what() }
                val meal = vm.mealNow()
                Action(t("Photo of food", "صورة طعام"), Icons.Rounded.CameraAlt, go { vm.day = vm.today; vm.open(Screen.Scan(ScanMode.FOOD, meal, vm.today)) })
                Action(t("Barcode or label", "باركود أو ملصق"), Icons.Rounded.QrCodeScanner, go { vm.day = vm.today; vm.open(Screen.Scan(ScanMode.PACK, meal, vm.today)) })
                Action(t("Find food", "ابحث عن طعام"), Icons.Rounded.Restaurant, go { vm.day = vm.today; vm.open(Screen.AddFood(meal, vm.today)) })
                Action(t("Glass of water", "كوب ماء"), Icons.Rounded.WaterDrop, go { vm.drink(250); vm.message = t("250 ml of water added", "تمت إضافة 250 مل من الماء") })
                Action(t("Weigh-in", "قياس الوزن"), Icons.Rounded.MonitorWeight, go { vm.open(Screen.Weight) })
                Action(t("Workout", "تمرين"), Icons.Rounded.PlayArrow, go { if (vm.data.draft != null) vm.open(Screen.WorkoutNow) else vm.tab(Screen.Train) })
            }
        }
        val turn by animateFloatAsState(if (open) 45f else 0f, label = "plus")
        val name = if (open) t("Close menu", "إغلاق القائمة") else t("Add", "إضافة")
        Box(Modifier.size(56.dp).press { open = !open }.shadow(6.dp, CircleShape).clip(CircleShape).background(if (pal.dark) Color(0xFF35363A) else Color.White).semantics { contentDescription = name }, Alignment.Center) {
            Icon(Icons.Rounded.Add, null, Modifier.size(32.dp).rotate(turn), tint = pal.accent)
        }
    }
}

@Composable
private fun Action(text: String, icon: ImageVector, onClick: () -> Unit) = Row(Modifier.press(onClick = onClick).padding(end = 6.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    Text(text, style = Type.body)
    Box(Modifier.size(44.dp).clip(CircleShape).background(pal.fill), Alignment.Center) { Icon(icon, null, Modifier.size(22.dp), tint = pal.accent) }
}

/** Short confirmation at the bottom that leaves by itself. */
@Composable
private fun Notice(vm: FitViewModel, modifier: Modifier) {
    var shown by remember { mutableStateOf("") }
    LaunchedEffect(vm.message) { vm.message?.let { shown = it; delay(2400); vm.message = null } }
    AnimatedVisibility(vm.message != null, modifier.padding(start = 16.dp, end = if (vm.stack.size > 1) 16.dp else 88.dp, bottom = 18.dp).then(if (vm.stack.size > 1) Modifier.navigationBarsPadding().padding(bottom = 72.dp) else Modifier), enter = slideInVertically { it } + fadeIn(), exit = fadeOut()) {
        Box(Modifier.fillMaxWidth().shadow(6.dp, RoundedCornerShape(8.dp)).clip(RoundedCornerShape(8.dp)).background(if (pal.dark) Color(0xFFE8EAED) else Color(0xFF323336)).padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(shown, style = Type.sub, color = if (pal.dark) Color(0xFF202125) else Color.White, textAlign = TextAlign.Start)
        }
    }
}
