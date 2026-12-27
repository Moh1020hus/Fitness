package app.offlinefit

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import app.offlinefit.core.t
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { val vm: FitViewModel = viewModel(); FitTheme(vm.arabic) { FitApp(vm) } }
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
    BackHandler(vm.stack.size == 1 && vm.screen != Screen.Today) { vm.tab(Screen.Today) }
    Box(Modifier.fillMaxSize().background(pal.page)) {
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
        ) { s ->
            when (s) {
                Screen.Today -> TodayScreen(vm)
                Screen.Train -> TrainScreen(vm)
                Screen.Progress -> ProgressScreen(vm)
                Screen.Me -> MeScreen(vm)
                Screen.EditProfile -> ProfileForm(vm, first = false)
                Screen.History -> HistoryScreen(vm)
                is Screen.AddFood -> AddFoodScreen(vm, s.meal, s.day)
                is Screen.Scan -> ScanScreen(vm, s)
                Screen.BuildPlan -> BuildPlanScreen(vm)
                Screen.Ideas -> IdeasScreen(vm)
                is Screen.EditPlan -> EditPlanScreen(vm, s.plan)
                Screen.WorkoutNow -> WorkoutScreen(vm)
            }
        }
        if (vm.stack.size == 1) TabBar(vm, Modifier.align(Alignment.BottomCenter))
        Notice(vm, Modifier.align(Alignment.TopCenter))
    }
}

/** Floating bar with the camera in the middle, because scanning is what the app is opened for most. */
@Composable
private fun TabBar(vm: FitViewModel, modifier: Modifier) =
    Row(
        modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp).fillMaxWidth().shadow(18.dp, RoundedCornerShape(34.dp), ambientColor = Color(0x33000000), spotColor = Color(0x33000000))
            .clip(RoundedCornerShape(34.dp)).background(if (pal.dark) Color(0xFF2A2A2C) else Color.White).padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Tab(vm, Screen.Today, t("Food", "الطعام"), Icons.Rounded.Restaurant)
        Tab(vm, Screen.Train, t("Training", "التدريب"), Icons.Rounded.FitnessCenter)
        Box(Modifier.weight(1f), Alignment.Center) {
            Box(Modifier.size(54.dp).press { vm.day = vm.today; vm.open(Screen.Scan(ScanMode.FOOD, vm.mealNow(), vm.today)) }.clip(CircleShape).background(pal.accent).semantics { contentDescription = t("Scan food or a label", "مسح طعام أو ملصق") }, Alignment.Center) {
                Icon(Icons.Rounded.CameraAlt, null, Modifier.size(26.dp), tint = pal.onAccent)
            }
        }
        Tab(vm, Screen.Progress, t("Progress", "التقدم"), Icons.Rounded.BarChart)
        Tab(vm, Screen.Me, t("My plan", "خطتي"), Icons.Rounded.Person)
    }

@Composable
private fun RowScope.Tab(vm: FitViewModel, s: Screen, label: String, icon: ImageVector) {
    val on = vm.screen == s
    Column(Modifier.weight(1f).heightIn(min = 54.dp).press(role = Role.Tab) { vm.tab(s) }.semantics { selected = on }, Arrangement.Center, Alignment.CenterHorizontally) {
        Icon(icon, null, Modifier.size(25.dp), tint = if (on) pal.accent else pal.soft)
        Text(label, style = Type.tiny.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium), color = if (on) pal.accent else pal.soft, maxLines = 1)
    }
}

/** Short confirmation that slides in under the clock and leaves by itself. */
@Composable
private fun Notice(vm: FitViewModel, modifier: Modifier) {
    var shown by remember { mutableStateOf("") }
    LaunchedEffect(vm.message) { vm.message?.let { shown = it; delay(2400); vm.message = null } }
    AnimatedVisibility(vm.message != null, modifier.statusBarsPadding().padding(top = 6.dp, start = 24.dp, end = 24.dp), enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut()) {
        Row(Modifier.shadow(12.dp, RoundedCornerShape(24.dp)).clip(RoundedCornerShape(24.dp)).background(if (pal.dark) Color(0xFF3A3A3C) else Color(0xFF1C1C1E)).padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.CheckCircle, null, Modifier.size(20.dp), tint = Color(0xFF30D158)); Spacer(Modifier.width(8.dp))
            Text(shown, style = Type.sub.copy(fontWeight = FontWeight.SemiBold), color = Color.White, textAlign = TextAlign.Start)
        }
    }
}
